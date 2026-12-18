// CMP 发布只创建草稿；同版本只能恢复同一提交的草稿，禁止改写已公开版本。
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const {execFileSync} = require('node:child_process');

const TAG_REF_PATTERN = /^refs\/tags\/(v[0-9]+\.[0-9]+\.[0-9]+(?:\.[0-9]+)?)$/;
const ACTIVE_RUN_STATUSES = new Set(['queued', 'in_progress', 'waiting', 'pending', 'requested']);
const DEFAULT_WAIT_TIMEOUT_MS = {
  desktop: 35 * 60 * 1000,
  ios: 150 * 60 * 1000,
};
const DEFAULT_POLL_INTERVAL_MS = 30 * 1000;

function metadata(source, context, commitCount) {
  const isManualCmp = context.eventName === 'workflow_dispatch' && context.ref === 'refs/heads/CMP';
  const isTagPush = context.eventName === 'push' && TAG_REF_PATTERN.test(context.ref || '');
  if (!isManualCmp && !isTagPush) {
    throw new Error('Run this workflow on a version tag push or manually on the CMP branch.');
  }
  if (!/^[0-9a-f]{40}$/.test(context.sha)) throw new Error('Invalid release commit.');
  const values = {};
  for (const line of source.replace(/^\uFEFF/, '').split(/\r?\n/)) {
    if (!line.trim() || /^\s*[#!]/.test(line)) continue;
    const match = line.match(/^\s*(COPYMANGA_VERSION_(?:BASE|HOTFIX|CODE))\s*=\s*(.*?)\s*$/);
    if (!match || Object.hasOwn(values, match[1])) throw new Error('Invalid version.properties.');
    values[match[1]] = match[2];
  }
  const base = values.COPYMANGA_VERSION_BASE;
  const hotfix = values.COPYMANGA_VERSION_HOTFIX;
  if (!/^\d+\.\d+\.\d+$/.test(base || '') || hotfix === undefined ||
      !/^\d*$/.test(hotfix)) {
    throw new Error('Invalid release version.');
  }
  const version = base + (hotfix ? '.' + hotfix : '');
  if (!Number.isSafeInteger(commitCount) || commitCount < 1 || commitCount > 2100000000) throw new Error('Invalid Git commit count.');
  // 重用迁移前标签的 IPA 时，清单须反映已打包的 Apple 构建号。
  const legacyCode = context.payload?.inputs?.release_tag?.trim() ? values.COPYMANGA_VERSION_CODE : undefined;
  if (legacyCode !== undefined && (!/^[1-9]\d*$/.test(legacyCode) || Number(legacyCode) > 2100000000)) {
    throw new Error('Invalid legacy build number.');
  }
  const shortCommit = context.sha.slice(0, 7);
  return {version, versionCode: legacyCode === undefined ? commitCount : Number(legacyCode), tag: 'v' + version, commit: context.sha,
    commitCount, shortCommit, buildVersion: version + '+' + commitCount,
    androidArtifactVersion: version + '-' + shortCommit + '+' + commitCount};
}

function readMetadata(root, context, git = execFileSync) {
  const options = {cwd: root, encoding: 'utf8'};
  if (git('git', ['rev-parse', '--verify', 'HEAD'], options).trim() !== context.sha) {
    throw new Error('Checkout does not match the release commit.');
  }
  if (git('git', ['rev-parse', '--is-shallow-repository'], options).trim() !== 'false') {
    throw new Error('Full Git history is required for artifact naming.');
  }
  const inputTag = (context.payload?.inputs?.release_tag || '').trim();
  if (inputTag && !/^v[0-9]+\.[0-9]+\.[0-9]+(?:\.[0-9]+)?$/.test(inputTag)) {
    throw new Error('Invalid release tag.');
  }
  const pushedTag = context.eventName === 'push' ? ((context.ref || '').match(TAG_REF_PATTERN)?.[1] || '') : '';
  const releaseTag = pushedTag || inputTag;
  const commit = inputTag ? git('git', ['rev-parse', '--verify', 'refs/tags/' + inputTag + '^{commit}'], options).trim() : context.sha;
  const commitCount = Number(git('git', ['rev-list', '--count', inputTag ? commit : 'HEAD'], options).trim());
  const source = inputTag ? git('git', ['show', commit + ':version.properties'], options) :
    fs.readFileSync(path.join(root, 'version.properties'), 'utf8');
  const meta = metadata(source, {...context, sha: commit}, commitCount);
  if (releaseTag && meta.tag !== releaseTag) throw new Error('Release tag does not match version.properties at its commit.');
  return meta;
}

function assertDraft(release, meta) {
  if (!release.draft) throw new Error('This version is already published; increase version.properties.');
  if (release.target_commitish !== meta.commit) {
    throw new Error('Existing draft belongs to another commit; use a new version or resolve it manually.');
  }
}

async function destination(github, context, meta) {
  // 先查标签引用（不存在为 404），再解析轻量及附注标签对应的提交。
  let tag;
  try {
    tag = await github.rest.git.getRef({...context.repo, ref: 'tags/' + meta.tag});
  } catch (error) {
    if (error.status !== 404) throw error;
  }
  if (tag) {
    const {data} = await github.rest.repos.getCommit({...context.repo, ref: meta.tag});
    if (data.sha !== meta.commit) throw new Error('Release tag points to another commit.');
  }
  const releases = await github.paginate(github.rest.repos.listReleases, {...context.repo, per_page: 100});
  const matching = releases.filter(item => item.tag_name === meta.tag);
  if (matching.length > 1) throw new Error('Multiple releases use this tag; resolve them manually.');
  if (matching[0]) assertDraft(matching[0], meta);
  return matching[0];
}

// 桌面/Android 可复用自动或补建构建，iOS 可复用手动或标签自动构建；所有产物必须属于同一提交。
const buildKinds = {
  desktop: {workflows: ['cmp-release.yml'], events: ['push', 'workflow_dispatch'], jobs: ['android', 'windows']},
  ios: {workflows: ['multiplatform-manual.yml', 'cmp-release.yml'], events: ['workflow_dispatch', 'push'], jobs: ['ios']},
};

async function inspectBuild(github, context, meta, workflowId, run, kind = 'desktop', workflowName = buildKinds[kind].workflows[0]) {
  const spec = buildKinds[kind];
  const repository = context.repo.owner + '/' + context.repo.repo;
  const allowedBranches = ['CMP', meta.tag];
  if (run.workflow_id !== workflowId || !spec.events.includes(run.event) || !allowedBranches.includes(run.head_branch) ||
      run.head_sha !== meta.commit || run.status !== 'completed' || run.conclusion !== 'success' ||
      run.repository?.full_name !== repository || run.head_repository?.full_name !== repository) return null;
  const params = {...context.repo, run_id: run.id, per_page: 100};
  const jobs = await github.paginate(github.rest.actions.listJobsForWorkflowRun, {...params, filter: 'latest'});
  if (!spec.jobs.every(name =>
    jobs.some(job => job.name === name && job.status === 'completed' && job.conclusion === 'success'))) return null;
  const artifacts = await github.paginate(github.rest.actions.listWorkflowRunArtifacts, params);
  const usable = artifact => Number.isSafeInteger(artifact.id) && artifact.id > 0 && artifact.expired === false &&
    Date.parse(artifact.expires_at) > Date.now() && artifact.size_in_bytes > 0 &&
    artifact.workflow_run?.id === run.id && artifact.workflow_run?.head_sha === meta.commit;
  const selected = spec.jobs.map(platform => {
    if (platform === 'ios') {
      // A draft-only rerun increments the workflow attempt without uploading a new IPA.
      const prefix = 'ios-device-ipa-' + meta.commit + '-';
      const candidates = artifacts.flatMap(artifact => {
        if (!usable(artifact) || !artifact.name?.startsWith(prefix)) return [];
        const suffix = artifact.name.slice(prefix.length);
        const attempt = Number(suffix);
        return /^[1-9][0-9]*$/.test(suffix) && Number.isSafeInteger(attempt) && attempt <= run.run_attempt
          ? [{artifact, attempt}] : [];
      }).sort((a, b) => b.attempt - a.attempt);
      if (!candidates.length || candidates[0].attempt === candidates[1]?.attempt) return null;
      return candidates[0].artifact;
    }
    const name = 'cmp-release-' + platform + '-' + run.id;
    const matches = artifacts.filter(artifact => artifact.name === name);
    return matches.length === 1 && usable(matches[0]) ? matches[0] : null;
  });
  if (selected.some(artifact => !artifact)) return null;
  return {
    workflow: workflowName,
    runId: run.id, runAttempt: run.run_attempt, workflowId,
    url: 'https://github.com/' + repository + '/actions/runs/' + run.id,
    ...(kind === 'ios' ? {iosArtifactId: selected[0].id} :
      {androidArtifactId: selected[0].id, windowsArtifactId: selected[1].id}),
  };
}

async function findCompletedBuild(github, context, meta, kind, {optional = false} = {}) {
  const spec = buildKinds[kind];
  const candidates = [];
  for (const workflowName of spec.workflows) {
    let workflow;
    try {
      ({data: workflow} = await github.rest.actions.getWorkflow({...context.repo, workflow_id: workflowName}));
    } catch (error) {
      if (optional && error.status === 404) continue;
      throw error;
    }
    const runs = await github.paginate(github.rest.actions.listWorkflowRuns, {
      ...context.repo, workflow_id: workflow.id, head_sha: meta.commit, status: 'success', per_page: 100,
    });
    for (const run of runs) candidates.push({workflowName, workflowId: workflow.id, run});
  }
  for (const {workflowName, workflowId, run} of candidates.sort((a, b) => b.run.id - a.run.id)) {
    const build = await inspectBuild(github, context, meta, workflowId, run, kind, workflowName);
    if (build) return build;
  }
  return null;
}

async function findActiveBuilds(github, context, meta, kind, {optional = false} = {}) {
  const spec = buildKinds[kind];
  const repository = context.repo.owner + '/' + context.repo.repo;
  const allowedBranches = ['CMP', meta.tag];
  const active = [];
  for (const workflowName of spec.workflows) {
    let workflow;
    try {
      ({data: workflow} = await github.rest.actions.getWorkflow({...context.repo, workflow_id: workflowName}));
    } catch (error) {
      if (optional && error.status === 404) continue;
      throw error;
    }
    const runs = await github.paginate(github.rest.actions.listWorkflowRuns, {
      ...context.repo, workflow_id: workflow.id, head_sha: meta.commit, per_page: 100,
    });
    for (const run of runs) {
      if (run.id === context.runId || run.workflow_id !== workflow.id || !ACTIVE_RUN_STATUSES.has(run.status) ||
          !spec.events.includes(run.event) || !allowedBranches.includes(run.head_branch) ||
          run.head_sha !== meta.commit ||
          run.repository?.full_name !== repository || run.head_repository?.full_name !== repository) continue;
      if (kind === 'ios' && workflowName === 'cmp-release.yml' && run.event === 'push' && run.head_branch === 'CMP') continue;
      const jobs = await github.paginate(github.rest.actions.listJobsForWorkflowRun, {
        ...context.repo, run_id: run.id, filter: 'latest', per_page: 100,
      });
      if (spec.jobs.some(name => jobs.some(job => job.name === name && job.status === 'completed' && job.conclusion !== 'success')) ||
          jobs.some(job => job.name === 'prepare' && job.status === 'completed' && job.conclusion !== 'success')) continue;
      active.push({id: run.id, url: 'https://github.com/' + repository + '/actions/runs/' + run.id});
    }
  }
  return active.sort((a, b) => b.id - a.id);
}

async function findBuild(github, context, meta, kind = 'desktop', {
  optional = false,
  wait = false,
  waitTimeoutMs = DEFAULT_WAIT_TIMEOUT_MS[kind],
  pollIntervalMs = DEFAULT_POLL_INTERVAL_MS,
  sleep = ms => new Promise(resolve => setTimeout(resolve, ms)),
  now = () => Date.now(),
  log = () => {},
} = {}) {
  const spec = buildKinds[kind];
  const deadline = now() + waitTimeoutMs;
  let logged = false;
  while (true) {
    const completed = await findCompletedBuild(github, context, meta, kind, {optional});
    if (completed) return completed;
    if (!wait) break;
    const active = await findActiveBuilds(github, context, meta, kind, {optional});
    if (!active.length) break;
    const remaining = deadline - now();
    if (remaining <= 0) {
      log('Timed out waiting for active ' + kind + ' build: ' + active[0].url);
      break;
    }
    if (!logged) {
      log('Waiting for active ' + kind + ' build to finish: ' + active.map(item => item.url).join(', '));
      logged = true;
    }
    await sleep(Math.min(pollIntervalMs, remaining));
  }
  if (optional) return null;
  throw new Error('No successful ' + spec.events.join('/') + ' build with complete, unexpired ' + spec.jobs.join('/') + ' artifacts for ' +
    meta.commit + '. Wait for the automatic build or rerun it, then run this release workflow again. No rebuild was started.');
}

async function verifyBuild(github, context, meta, sourceBuild, kind = 'desktop') {
  const spec = buildKinds[kind];
  if (!sourceBuild || !Number.isSafeInteger(sourceBuild.runId) || sourceBuild.runId < 1) {
    throw new Error('A pinned source build is required.');
  }
  const workflowName = sourceBuild.workflow || spec.workflows[0];
  if (!spec.workflows.includes(workflowName)) {
    throw new Error('Source build workflow is not eligible.');
  }
  const {data: workflow} = await github.rest.actions.getWorkflow({...context.repo, workflow_id: workflowName});
  const {data: run} = await github.rest.actions.getWorkflowRun({...context.repo, run_id: sourceBuild.runId});
  const current = await inspectBuild(github, context, meta, workflow.id, run, kind, workflowName);
  if (!current || Object.keys(current).some(key => current[key] !== sourceBuild[key])) {
    throw new Error('Source build or artifacts changed or expired; run the release workflow again.');
  }
  return current;
}

function currentBuild(context) {
  if (!Number.isSafeInteger(context.runId) || context.runId < 1) {
    throw new Error('A valid current workflow run ID is required.');
  }
  const repository = context.repo.owner + '/' + context.repo.repo;
  return {
    workflow: 'cmp-release.yml',
    runId: context.runId,
    runAttempt: Number(process.env.GITHUB_RUN_ATTEMPT || 1),
    url: 'https://github.com/' + repository + '/actions/runs/' + context.runId,
    source: 'current-run',
  };
}

function binaries(meta) {
  return [
    ...['armeabi-v7a', 'arm64-v8a', 'x86_64', 'universal'].map(
      abi => 'CopyMangaNeo_android_' + meta.androidArtifactVersion + '_' + abi + '.apk'),
    'CopyMangaNeo_windows_' + meta.buildVersion + '_x64_portable.zip',
    'CopyMangaNeo_windows_' + meta.buildVersion + '_x64_setup.exe',
    'CopyMangaNeo_ios_' + meta.buildVersion + '_arm64_unsigned.ipa',
  ];
}

function prepareAssets(directory, meta, sourceBuild, sourceIosBuild) {
  const names = binaries(meta);
  const checksummed = names.filter(name => /\.(exe|zip|ipa)$/.test(name));
  const expected = [...names, ...checksummed.map(name => name + '.sha256'), 'ios-device-build.json'].sort();
  const actual = fs.readdirSync(directory).sort();
  if (JSON.stringify(actual) !== JSON.stringify(expected)) {
    throw new Error('Release assets must contain exactly four APKs, Windows EXE/ZIP, iOS IPA, their supplied checksums and the iOS manifest.');
  }
  const hashes = {};
  for (const name of names) {
    const file = path.join(directory, name);
    if (!fs.lstatSync(file).isFile() || fs.statSync(file).size === 0) throw new Error('Empty or invalid asset: ' + name);
    hashes[name] = crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
  }
  for (const name of checksummed) {
    const checksum = fs.readFileSync(path.join(directory, name + '.sha256'), 'utf8').trim();
    if (checksum !== hashes[name] + '  ' + name) throw new Error('Artifact checksum mismatch: ' + name);
  }
  const iosName = names.find(name => name.endsWith('.ipa'));
  const ios = JSON.parse(fs.readFileSync(path.join(directory, 'ios-device-build.json'), 'utf8'));
  if (ios.commit !== meta.commit || ios.version !== meta.version || String(ios.build) !== String(meta.versionCode) ||
      ios.commitCount !== meta.commitCount || ios.buildVersion !== meta.buildVersion ||
      ios.bundleId !== 'com.rchdliang.copymanga-neo' || ios.platform !== 'iphoneos' ||
      ios.architecture !== 'arm64' || ios.signed !== false || ios.artifact !== iosName || ios.sha256 !== hashes[iosName]) {
    throw new Error('iOS manifest does not match release commit, version, device platform or IPA checksum.');
  }
  fs.writeFileSync(path.join(directory, 'release-manifest.json'), JSON.stringify({
    ...meta, sourceBuild, sourceIosBuild, platforms: ['android', 'windows-x64', 'ios-arm64'], sha256: hashes,
  }, null, 2) + '\n');
  // iOS 专用清单仅作为 Actions 输入参与校验，不上传到 Release。
  return [...names, 'release-manifest.json'];
}

async function prepare({github, context, core, root = process.cwd(), git = execFileSync, waitOptions = {}}) {
  const meta = readMetadata(root, context, git);
  await destination(github, context, meta);
  const log = message => core.info(message);
  const [sourceBuild, sourceIosBuild] = await Promise.all([
    findBuild(github, context, meta, 'desktop', {optional: true, wait: true, log, ...waitOptions}),
    findBuild(github, context, meta, 'ios', {optional: true, wait: true, log, ...waitOptions}),
  ]);
  core.setOutput('release_commit', meta.commit);
  core.setOutput('need_desktop', sourceBuild ? 'false' : 'true');
  core.setOutput('need_ios', sourceIosBuild ? 'false' : 'true');
  core.setOutput('source_ios_build', sourceIosBuild || '');
  core.setOutput('ios_run_id', sourceIosBuild ? sourceIosBuild.runId : '');
  core.setOutput('ios_artifact_id', sourceIosBuild ? sourceIosBuild.iosArtifactId : '');
  core.setOutput('source_build', sourceBuild || '');
  core.setOutput('source_run_id', sourceBuild ? sourceBuild.runId : '');
  core.setOutput('android_artifact_id', sourceBuild ? sourceBuild.androidArtifactId : '');
  core.setOutput('windows_artifact_id', sourceBuild ? sourceBuild.windowsArtifactId : '');
  core.info(sourceBuild ? 'Reuse automatic build: ' + sourceBuild.url : 'Build desktop/Android in current run.');
  core.info(sourceIosBuild ? 'Reuse iOS build: ' + sourceIosBuild.url : 'Build iOS in current run.');
  core.info('CMP ' + meta.buildVersion + ', commit ' + meta.commit);
  return meta;
}

async function publish({github, context, core, sourceBuild = null, sourceIosBuild = null, builtDesktop = false, builtIos = false, root = process.cwd(), git = execFileSync}) {
  const meta = readMetadata(root, context, git);
  let release = await destination(github, context, meta);
  sourceBuild = builtDesktop ? currentBuild(context) : await verifyBuild(github, context, meta, sourceBuild);
  sourceIosBuild = builtIos ? currentBuild(context) : await verifyBuild(github, context, meta, sourceIosBuild, 'ios');
  const directory = path.join(root, 'release-assets');
  const files = prepareAssets(directory, meta, sourceBuild, sourceIosBuild);
  const desktopLabel = (builtDesktop ? '本次补建桌面/Android：' : '复用自动构建：') + sourceBuild.url;
  const iosLabel = (builtIos ? '本次补建 iOS：' : '复用 iOS 构建：') + sourceIosBuild.url;
  if (!release) {
    const {data} = await github.rest.repos.createRelease({
      ...context.repo,
      tag_name: meta.tag,
      target_commitish: meta.commit,
      name: 'CopyManga Neo CMP v' + meta.version,
      draft: true,
      prerelease: false,
      make_latest: 'false',
      body: [
        '本次提供 Android、Windows x64 和 iOS ARM64。',
        '',
        '- Android：正式签名 Release APK；普通 ARM64 手机选择 arm64-v8a，不确定时选择 universal。',
        '- Windows：x64 安装程序及免安装 ZIP，无需另装 Java；ZIP 解压后运行 CopyMangaNeo.exe，保留同目录运行库和资源。',
        '- 免安装 ZIP 仍使用当前用户的数据目录，与安装版共用资料及单实例锁。',
        '- iOS：未签名真机 IPA，需要通过 SideStore / AltStore 等工具自行签名安装，不是 App Store 安装包。',
        '- GitHub 附件提供 SHA-256 摘要；构建清单记录来源提交、构建运行及校验值，不另附 .sha256 文件。',
        '',
        '版本 ' + meta.buildVersion,
        '源码提交：' + meta.commit,
        desktopLabel,
        iosLabel,
        '',
        '发布前请补充更新说明，并用本页附件完成三端安装、启动、阅读及升级后的数据保留验收。',
        '构建通过不代表设备验收完成。本工作流不会自动公开发布。',
      ].join('\n'),
    });
    release = data;
  }
  assertDraft(release, meta);
  const params = {...context.repo, release_id: release.id};
  const existing = await github.paginate(github.rest.repos.listReleaseAssets, {...params, per_page: 100});
  if (existing.some(asset => !files.includes(asset.name))) {
    throw new Error('Draft contains unexpected assets; review it manually before retrying.');
  }
  // 每次写附件前重新检查草稿状态；失败后可重跑同一提交，不覆盖人工编辑的说明。
  for (const name of files) {
    const {data: current} = await github.rest.repos.getRelease(params);
    assertDraft(current, meta);
    const previous = existing.find(asset => asset.name === name);
    if (previous) await github.rest.repos.deleteReleaseAsset({...context.repo, asset_id: previous.id});
    const data = fs.readFileSync(path.join(directory, name));
    await github.rest.repos.uploadReleaseAsset({
      ...params, name, data,
      headers: {'content-type': 'application/octet-stream', 'content-length': data.length},
    });
  }
  const {data: finalRelease} = await github.rest.repos.getRelease(params);
  assertDraft(finalRelease, meta);
  const uploaded = await github.paginate(github.rest.repos.listReleaseAssets, {...params, per_page: 100});
  if (JSON.stringify(uploaded.map(asset => asset.name).sort()) !== JSON.stringify([...files].sort())) {
    throw new Error('Draft asset list is incomplete; rerun the draft job.');
  }
  await core.summary.addHeading('CMP Release 草稿')
    .addLink(meta.tag, finalRelease.html_url)
    .addRaw('\n\n' + desktopLabel)
    .addRaw('\n\n' + iosLabel)
    .addRaw('\n\n仅创建草稿；请验收附件、补充更新说明后手动发布。\n').write();
}

module.exports = {metadata, readMetadata, assertDraft, destination, findBuild, verifyBuild, binaries, prepareAssets, prepare, publish};
