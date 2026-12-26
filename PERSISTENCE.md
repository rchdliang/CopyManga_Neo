# 首发后的本地数据契约

Android 宿主的 Debug / Release 均使用 `com.rchdliang.copymanga_neo`，显示名称为 `CopyManga Neo`。独立 Android 分支使用 `com.rchdliang.copymanga_neo.Android`，两个实现独立安装和存储；首发后保持这些安装标识稳定。

普通文档由 DocumentStore 管理。公开后的磁盘格式为：

```json
{"format":"copymanga.document/app-settings.json","schemaVersion":1,"payload":{}}
```

示例 payload 仅演示信封，实际字段由对应文档的 serializer 和 validate 定义。

## 文档版本与迁移

- 每个文档独立维护 schemaVersion；不得使用应用构建号替代数据版本。
- 文件名及 format 是稳定身份；不兼容字段/枚举/语义变更必须递增版本，提供旧版本到下一版的纯 JSON 转换。
- DocumentStore 的 migrations 参数以起始版本为键，逐步迁移直到目标版本。转换不能发网络请求或修改其他文件。
- 先解码并校验完整结果，再保存原件到 `<key>.before-v<目标版本>`，最后原子提交。失败不发布新内存状态，原件可重试。
- 高版本、同版本未知字段、缺迁移步骤、损坏或超限一律阻止写入，不默认空值后保存。
- 未发布的裸 payload 只做版本 0 → 1 的信封封装；不承诺维护历史开发格式。
- 文档加载必须发生在消费者开始写入之前。跨文档操作需要恢复日志，不能把多个原子写当作一个事务。

保留 DocumentMigrationTest 中的高版本、缺迁移、中断与原件保护检查，后续每个公开格式保存脱敏样本。凭据与普通文档分开存放；平台实现及内存回退见下方说明。

## 备份与恢复

存储与数据中的「备份与恢复」读写同一个分项备份。新文件使用 ZIP/ZIP64 的 STORE 条目，首项 `backup.json` 的格式标识为 `copymanga-neo-backup`，版本为 1。导出仅写入勾选范围。导入先读取清单，再逐项选择跳过、合并或替换。读取与恢复会校验各条目的长度、CRC、目录、数据类型及离线文件与索引的对应关系。

| 范围 | 合并行为 |
| --- | --- |
| 偏好设置 | 采用备份全局偏好，合并逐漫画设置、逐书插图选项和配页。黑名单按 WebDAV 的逐条版本规则合并，保留解除屏蔽记录。选择替换时以备份名单为准，冲突条目的版本递增。 |
| 书签与标注 | 书签按作品、章节及位置去重，标注按身份和修改时间合并。 |
| 阅读记录 | 合并历史、删除标记、待同步进度与书架阅读状态。 |
| 已下载漫画 | 按章节补入图片、离线索引和已有评论，完整的本地章节优先。 |
| 已下载轻小说 | 恢复主动下载的分卷，同一正文与目录版本合并已保存的插图。 |
| 账号登录状态 | 按请求模式补入尚未登录的会话。备份密码保护会话及其关联请求身份，登录密码不进入 ZIP。恢复时通过现有账号接口校验会话。 |

替换只作用于所选范围。书签和历史共享一个磁盘文档，恢复在启动时按两种独立策略组合，保留其他范围及暂存后产生的本地修改。下载内容包括实际图片、正文和插图，临时阅读缓存、下载队列、网络连接配置、WebDAV 密码与诊断日志不在分项备份中。登录项默认不选。

导入的数据先写入专用暂存目录。重启前可以取消，启动时在后台任务和数据仓库打开前保存撤销副本，再按持久化阶段提交或回滚。账号单项恢复可即时生效。组合恢复在支持系统凭据库的宿主暂存受保护的会话。仅支持内存会话的宿主在重启后通过存储与数据解锁账号，其余所选数据已先行恢复。

登录条目 `accounts.enc` 使用独立的 v1 密文格式。PBKDF2-HMAC-SHA256 以 16 字节随机盐、600,000 轮派生 64 字节密钥，前后各 32 字节分别用于 AES-256-CBC 和 HMAC-SHA256。认证覆盖版本字节、盐、随机 IV 和密文，校验成功后才解密。仅账号范围需要备份密码。单张图片和单份文档独立读取，漫画的章节及评论分条写入 ZIP。

### 已发布 JSON 兼容格式

已发布的轻量设置文件使用 `copymanga-neo-settings` / version 2。新入口导入其中实际存在的设置、书签和历史，保留目标设备上该格式未写出的逐漫画布局、翻页动画、配页边界和小说标注。旧版完整用户文件使用 `copymanga-neo-user-data` / version 1 / storage `portable-v1`。原 Android 分支的 `android-v1` 由原分支恢复。

白名单：应用设置、逐漫画阅读偏好、小说偏好、逐小说插图模糊、小说标注、本地历史/位置/书签、待同步进度、阅读工具和屏蔽标签。排除网络身份、登录凭据、下载内容/队列、导出任务及日志。个人数据包含账号标识和标注正文，应由用户妥善保管。

用户文件上限 48 MiB，单文档上限 16 MiB。导入校验类型、字段、协议版本与固定清单；不接受任意磁盘路径。增加新用户数据文档时同步维护白名单、格式版本及往返测试。

恢复通过明确的用户确认覆盖全部白名单数据，重启前可取消。在 PortableAppGraph 创建任何仓库或后台消费者前：

1. prepared：暂存目标，当前会话不变。
2. applying：持久记录重启时的原始快照，再写目标。
3. committed：确认全部提交；即使清理日志失败，也不重放覆盖用户后续改动。
4. rolled-back：写入失败时恢复原始快照并提示。双重失败保留日志并阻止正常启动，修复存储后重试。

进程中断后的 applying 可以幂等重放。UserDataRestoreTest 检查中断、回滚、取消和提交标志；UserDataBackupTest 检查小说标注/偏好往返与凭据/下载排除。

完整恢复不重新绑定设备凭据或文件选择器权限。iOS 重签名、更换签名账号、覆盖安装及系统恢复仍需真实设备验收。

## WebDAV 自动同步

在「我的 → 存储与数据 → WebDAV 同步」填写已存在的可写目录、用户名和应用密码。应用首次同步时会在该目录内创建 `CopyManga Neo` 文件夹。如果给出的地址已指向这个文件夹，应用会直接使用它。翻页和滚动持续保存到本机。阅读中切换章节或分卷默认合并 5 分钟内的连续切章后再同步，避免连续追漫高频上传；退出阅读器、编辑书签或标注、增删黑名单、删除历史时合并 1 秒内的连续事件并立即触发同步。打开或恢复应用时立即检查，持续前台使用时最多间隔 15 分钟检查一次，可以随时点「立即同步」。锁屏、断网或结束进程前已保存的进度会在下次成功连接时合并。

同步范围为游客与各账号的阅读历史（保留所有已读章节标识与页码/位置）、书签、小说标注、书架阅读状态，以及全局内容黑名单（标签、漫画、轻小说）。黑名单保留用于管理的作品标题。阅读数据的同步载荷省略默认值与可联网重建的展示元数据（作品标题、封面、作者）及书架全量目录列表，合并回本机时保留本机已有展示元数据与目录缓存，未命中的新作品在联网刷新后自动补齐。所有偏好均由本机管理，包括字体与排版、屏幕方向、逐书阅读设置、主题、标签黑名单开关、命中作品的显示方式和下载设置。支持系统凭据存储的平台单独保存 WebDAV 密码，缺少密钥环的桌面环境需要在下次启动时重新输入。

黑名单使用 v2 设备快照的可选顶层字段 `blacklist`。旧快照缺少该字段时保留本机名单。每条记录独立计数，解除屏蔽后保留版本号，合并时较高版本优先，同版本优先解除。重新屏蔽会递增版本号。

WebDAV 格式 v2 采用每设备独立文件架构。每台设备拥有唯一设备标识，只在同步目录中写入自己经 gzip 压缩的 `copymanga-neo-device-<设备标识>.json.gz` 完整快照，避免多设备争写同一文件。同步时先通过 `PROPFIND (Depth: 1)` 列出目录，按 ETag 跳过未变化的其他设备文件；仅拉取有更新的设备文件，并以本机上次见到的该设备快照作为基线做三方合并。若目录中尚无任何 v2 设备文件但存在有效的旧版 `copymanga-neo-sync-v1.json`，首次同步会自动单向迁入旧版数据；若旧版文件已损坏或为空则跳过，不阻塞同步。

本机用上次确认的数据与各设备基线合并并发更新。历史清除标记、精确位置优先规则和标注修改时间参与裁决。本地检查点与双槽快照文件（`webdav-base-0.json` / `webdav-base-1.json`）原子切换，记录尚待应用的本机差异和各设备基线。单个远端文件上限 48 MiB，历史与书签分区上限 8 MiB，其他阅读分区各 16 MiB。超限时会停止上传并提示清理。

从 ZIP 恢复部分阅读数据后，WebDAV 保留上一次共同基线。替换恢复只撤销相应分组尚未完成的本地重放。其他分组沿用原基线识别其他设备已经同步的修改和删除。

Android 版需要 HTTPS 地址。服务器需要支持 `PROPFIND (Depth: 1)`、`MKCOL`、`PUT`、`GET`、`DELETE` 和普通 `MOVE (Overwrite: T)`（不依赖 RFC 4918 `If` 条件头，兼容 Koofr、坚果云、Alist、Nextcloud 等主流 WebDAV 服务）。应用启动后首次写入同步目录时，先用两个临时文件验证 `PUT` 校验和 `MOVE (Overwrite: T)` 覆盖替换是否正常工作；不支持时停止写入以免损坏数据。

写入时先上传到同目录的独立临时文件，读回比对内容完全一致后，再用 `MOVE (Overwrite: T)` 原子替换本机专属设备文件。退到后台会停止前台轮询，已开始的单个文件写入最多继续 90 秒，失败后会尝试清理本次临时文件；网络失败按指数退避重试（45 秒起，错开 60 秒空闲断开边界），认证/损坏/协议不兼容等持久错误拉长到 15 分钟后再检查。断网或进程终止可能遗留 `copymanga-neo-<随机标识>.tmp`，同步时自动忽略 `.tmp` 文件。

## 阅读设置与重置范围

- `comic-reader-settings.json` 保存全局显示默认值与按漫画键保存的 `ReaderPreferences`。页面布局 `pageLayout` 默认 `SINGLE`；方向、缩放和屏幕方向与布局一起保存为漫画快照。各漫画的设置独立保存。
- “重置显示设置”写入当前全局方向/缩放/屏幕方向的快照，并明确将当前漫画布局设为 `SINGLE`；不删除条目，不清其他漫画、章节配页或全局工具。
- `reader-tools.json` 保存全局翻页动画、音量键翻页、连续跨章、评论、自动阅读间隔及图片加载偏好。`pairingRestarts` 在其中按章节键保存排序去重后的原图索引边界；“恢复默认配页”只清当前章。遗留工具 `pageLayout` 字段不是当前布局 UI 的读写来源。
- 锐化强度与重新开启时的恢复值也在 `reader-tools.json` 全局保存，默认关闭。同尺寸修复保存 `restorationMode`、`restorationLastMode`、`restoreLevel` 与 `restoreSoftLevel`，模式默认关闭，两组档位分别记忆且默认 M；设置备份包含这些字段，旧备份缺少时使用默认值。
- 原图锚点用于历史与书签，双页视觉位置不替代原图索引。当前修复页面身份和处理状态仅在内存中存在，不写入历史或备份。

对应源码：[`PortablePreferences.kt`](shared/src/commonMain/kotlin/com/rchdliang/copymanga_neo/data/local/portable/PortablePreferences.kt)、[`PortableReaderTools.kt`](shared/src/commonMain/kotlin/com/rchdliang/copymanga_neo/data/local/portable/PortableReaderTools.kt)、[`PortableBackupCodec.kt`](shared/src/commonMain/kotlin/com/rchdliang/copymanga_neo/data/local/portable/PortableBackupCodec.kt)、[`PortableUserDataBackup.kt`](shared/src/commonMain/kotlin/com/rchdliang/copymanga_neo/data/local/portable/PortableUserDataBackup.kt)。完整用户数据备份包含上述漫画偏好和阅读工具文档；轻量导入的逐漫画回滚仅还原仍等于该次导入值的记录，保护导入后的用户编辑。

## 画质修复资源与结果

- Anime4K Restore / RestoreSoft 各五档编译为 SPIR-V 随 CMP Android、Windows、Linux 包分发，无运行时模型下载或推理临时图片文件。桌面 JNI 库校验后提取至 `~/.cache/copymanga-neo/reader-restore-runtime/<摘要>`，Android 使用安装的原生库。
- 输出按源位图身份、generationId、页面与模型/档位缓存在阅读会话内存中，最多两份输出、总输出位图最多 32 MiB；源位图、GPU 资源和活跃绘制引用另计。
- 后台/非活动路由清空缓存及 GPU 资源，会话关闭释放专用线程；修复结果不在备份白名单中。
- 实现范围和未验证限制见 [画质修复说明](docs/READER-RESTORATION.md)。

## 平台存储边界

各平台在应用数据根目录下按下表存放文档。`DocumentStorage` 仍接受原文件名，ZIP 条目、还原事务、WebDAV 数据和文档信封继续使用原有逻辑键。

| 目录 | 文档 |
|---|---|
| `settings/` | 应用和逐书偏好、阅读工具、屏蔽标签、设备请求身份、网络与 WebDAV 配置、日志开关 |
| `reading/` | 阅读历史与书签、进度、书架阅读状态和小说标注 |
| `sync/` | WebDAV 检查点、两个基线槽和恢复后的同步标记 |
| `downloads/` | 下载索引、队列和旧下载清理标记 |
| `exports/` | 漫画导出任务、进度、草稿及其索引，小说插图导出记录及其索引 |
| `metadata/` | 漫画卡片元数据、公共题材目录、简繁字典 |
| `backup/` | 备份暂存、待恢复、不可用任务和旧版恢复事务记录 |

首次读写之前，存储层扫描旧 `settings/` 的直属文件。已识别的文档及其 `.before-vN` 原件先复制到临时目录，校验 SHA-256 后原子发布，再移除旧文件。中断后下次启动继续。同名且内容相同的文件去重；内容不同则使用新位置，并保存旧原件到 `migration-conflicts/<分类>/<SHA-256>/<原文件名>`。未知文件留在原处。Android 云备份同时排除新旧布局中依赖离线文件的索引、任务和票据，以及迁移暂存和冲突副本。

网络请求日志的 16 个轮转分片保存在应用数据目录的 `diagnostics/network/`，开关与当前槽位保存在 `settings/network-log-settings.json`。从 v1.1.3 升级时逐个原子移动旧分片，中途退出可在下次初始化时继续。同名分片内容相同只保留一份，内容不同则将旧分片保存为带摘要的历史副本，日志导出和清空均包含这些副本。

启动时仅清理上表所列目录直属、修改时间已满 24 小时的数字命名 `.write-*.tmp` 普通文件。新版 `shared-public-theme-catalogs` 从磁盘加载并通过校验后才删除旧 `public-theme-catalogs`。

- Android 的应用数据根目录是 `filesDir/shared-data`，下载内容在 `filesDir/shared-data/content`，图片缓存在 `cacheDir/shared-images`。凭据由 Android Keystore 配合 AES-GCM 加密，密文在 `noBackupFilesDir/shared-credentials.bin`。旧云备份在新安装上留下的无图片章节记录会在启动时核对。
- Windows：普通数据由桌面宿主的数据目录管理；凭据通过当前用户 DPAPI 加密后存盘。Linux 使用 Secret Service/libsecret，不以普通明文文件替代；安全存储工具不可用时，桌面宿主只保留本次会话的内存凭据并提示用户。
- iOS：普通数据在 Application Support 下的 `CopyMangaNeo` 目录，凭据使用 Keychain。这里只说明实现，不代表已完成实机验证。

对应入口：`shared/src/{androidMain,desktopMain,iosMain}/kotlin/com/rchdliang/copymanga_neo/multiplatform/app/` 下的平台 Graph，以及各平台的安全凭据适配器。维护计划调整不改变包名、文档身份或备份格式，也不触发自动清空、跨分支迁移或恢复。
