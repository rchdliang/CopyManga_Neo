import java.util.Properties

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    // 覆盖 Compose 自动带入的 1.2.0，使用已修复 Gradle 9.8 弃用 API 的版本。
    alias(libs.plugins.compose.hot.reload) apply false
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
}


apply(from = "gradle/reader-restore.gradle.kts")

// 同一文件也由 iOS xcconfig 直接包含；所有发布版本只在此文件中维护。
val releaseProperties = providers.fileContents(layout.projectDirectory.file("version.properties"))
    .asText.map { text -> Properties().apply { text.reader().use { load(it) } } }.get()
val releaseVersionBase = releaseProperties.getProperty("COPYMANGA_VERSION_BASE")?.trim().orEmpty()
val releaseVersionHotfix = releaseProperties.getProperty("COPYMANGA_VERSION_HOTFIX")?.trim().orEmpty()
val releaseVersionName = releaseVersionBase + releaseVersionHotfix.takeIf { it.isNotEmpty() }?.let { ".$it" }.orEmpty()
val releaseVersionCode = releaseProperties.getProperty("COPYMANGA_VERSION_CODE")?.trim()?.toIntOrNull()
require(releaseVersionBase.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+"))) {
    "version.properties: COPYMANGA_VERSION_BASE 必须是三段数值版本号"
}
require(releaseVersionHotfix.isEmpty() || releaseVersionHotfix.matches(Regex("[0-9]+"))) {
    "version.properties: COPYMANGA_VERSION_HOTFIX 必须为空或数值修订号"
}
require(releaseVersionCode != null && releaseVersionCode in 1..2_100_000_000) {
    "version.properties: COPYMANGA_VERSION_CODE 必须是有效的正整数构建号"
}
// 关于页和 Android versionCode 共用完整历史的提交数，Provider 会跟踪 Git 输出。
val shallowRepository = providers.exec {
    workingDir(rootDir)
    commandLine("git", "rev-parse", "--is-shallow-repository")
}.standardOutput.asText.get().trim()
require(shallowRepository == "false") {
    "构建版本需要完整 Git 历史；请执行 git fetch --unshallow，CI checkout 使用 fetch-depth: 0"
}
val gitCommitCount = providers.exec {
    workingDir(rootDir)
    commandLine("git", "rev-list", "--count", "HEAD")
}.standardOutput.asText.get().trim().toIntOrNull()
require(gitCommitCount != null && gitCommitCount in 1..2_100_000_000) {
    "Git 提交数必须在 Android versionCode 的有效范围 1..2100000000 内"
}

// 系统包管理器版本使用提交哈希的前七位。
val gitCommitHash = providers.exec {
    workingDir(rootDir)
    commandLine("git", "rev-parse", "--verify", "HEAD")
}.standardOutput.asText.get().trim()
require(gitCommitHash.matches(Regex("[0-9a-f]{40}|[0-9a-f]{64}"))) { "无法读取有效的 Git 提交哈希" }

// 分别维护数字发布版本、应用内显示版本和 Android 系统安装包版本。
extra["copyMangaVersionName"] = releaseVersionName
extra["copyMangaBuildVersionName"] = "$releaseVersionName+$gitCommitCount"
extra["copyMangaPackageVersionName"] = "$releaseVersionName-${gitCommitHash.take(7)}"
extra["copyMangaAndroidVersionCode"] = gitCommitCount
extra["copyMangaAndroidArtifactVersion"] = "$releaseVersionName-${gitCommitHash.take(7)}+$gitCommitCount"
extra["copyMangaVersionCode"] = releaseVersionCode
// Windows 安装包只支持三段数值，使用递增构建号保证修订版本仍能升级。
extra["copyMangaWindowsVersion"] = releaseVersionBase.substringBeforeLast('.') + ".$releaseVersionCode"
