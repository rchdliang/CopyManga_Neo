import dev.nucleusframework.desktop.application.dsl.NativeImageMarch
import dev.nucleusframework.desktop.application.dsl.TargetFormat
import dev.nucleusframework.desktop.application.tasks.AbstractUnpackNucleusNativesTask
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.nio.file.FileSystems
import java.nio.file.Files

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.nucleus)
}

val hostIsMacOS = System.getProperty("os.name").startsWith("Mac", true)

kotlin {
    jvmToolchain(21)
    sourceSets.main {
        kotlin.srcDir("src/native/kotlin")
        kotlin.exclude("**/Main.kt")
    }
}
dependencies {
    testImplementation(kotlin("test"))
    implementation(project(":shared"))
    implementation(libs.compose.multiplatform.desktop)
    implementation(libs.compose.multiplatform.material3)
    implementation(libs.multiplatform.lifecycle.viewmodel)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.nucleus.application)
    implementation(libs.nucleus.window.runtime)
    implementation(libs.nucleus.taskbar.tao)
    implementation(libs.nucleus.tray)
    implementation(libs.nucleus.notifications)
}
tasks.processResources { from("icons/copymanga-neo.ico") }

// Nucleus 直接扫描 shared 的资源目录，生成 Native Image 元数据前要先准备模型和 JNI 库。
tasks.matching { it.name == "generateGraalvmProjectResourceMetadata" }.configureEach {
    dependsOn(rootProject.tasks.named("prepareReaderRestoreModels"))
    if (rootProject.extra["readerRestoreDesktopSupported"] == true) {
        dependsOn(rootProject.tasks.named("prepareReaderRestoreDesktop"))
    }
}

nucleus.application {
    mainClass = "com.rchdliang.copymanga_neo.desktop.NativeMainKt"
    if (hostIsMacOS) jvmArgs("-XstartOnFirstThread")
    graalvm {
        isEnabled = !hostIsMacOS
        imageName = "CopyMangaNeo"
        toolchain { version = libs.versions.graalvm.get() }
        march = NativeImageMarch.COMPATIBILITY
        allCharsets = true
        buildArgs.addAll(
            "-J-Xmx" + providers.gradleProperty("nativeBuildHeap").getOrElse("8g"),
            "--parallelism=2",
            "--enable-native-access=ALL-UNNAMED"
        )
    }
    nativeDistributions {
        // JVM 分发包保留动态加载的字符集和桌面运行所需模块。
        modules("java.instrument", "java.management", "jdk.unsupported", "jdk.charsets")
        packageName = "CopyMangaNeo"
        packageVersion = rootProject.extra["copyMangaVersionName"] as String
        description = "CopyManga Neo multiplatform client"
        vendor = "rchdliang"
        if (hostIsMacOS) targetFormats(TargetFormat.Dmg, TargetFormat.Zip)
        else targetFormats(TargetFormat.Portable)
        macOS {
            bundleID = "com.rchdliang.copymanga_neo.desktop"
            dockName = "CopyManga Neo"
            appCategory = "public.app-category.entertainment"
            minimumSystemVersion = "12.0"
            // macOS 安装版本只能有三段；修订号继续通过构建号区分。
            packageVersion = rootProject.extra["copyMangaWindowsVersion"] as String
            packageBuildVersion = (rootProject.extra["copyMangaVersionCode"] as Int).toString()
            iconFile.set(project.file("icons/copymanga-neo.icns"))
        }
        windows {
            packageVersion = rootProject.extra["copyMangaWindowsVersion"] as String
            iconFile.set(project.file("icons/copymanga-neo.ico"))
        }
    }
}

// 保留插件的 JVM 开发/分发任务；原生编译只由 Graalvm 专用任务或安装包入口触发。
// 两种运行方式使用同一个 NativeMainKt 与 Nucleus Tao 窗口，无需切换项目模型。
tasks.matching { it.name == "run" }.configureEach {
    description = "Run the Nucleus/Tao desktop app on the JVM (no Native Image build)"
}
if (!hostIsMacOS) {
    // 只调整 Native Image 的输入副本，保留 JVM 分发包和依赖缓存原样。
    tasks.withType<AbstractUnpackNucleusNativesTask>().configureEach {
        val imageJar = strippedJar
        doLast {
            FileSystems.newFileSystem(imageJar.get().asFile.toPath()).use { jar ->
                val metadata = jar.getPath("/META-INF/native-image/dev.nucleusframework")
                val tray = metadata.resolve("composenativetray")
                val legacy = tray.resolve("native-image.properties")
                val config = tray.resolve("reachability-metadata.json")
                // Tray 2.1.7 已在 JSON 中注册同一目录，旧实验参数不再需要。
                if (Files.exists(legacy) && Files.exists(config) &&
                    Files.readString(legacy).trim() == "Args = -H:IncludeResources=composetray/native/.*"
                ) {
                    val data = JsonSlurper().parseText(Files.readString(config)) as Map<*, *>
                    val resources = data["resources"] as? List<*>
                    if (resources?.contains(mapOf("glob" to "composetray/native/**")) == true) {
                        Files.delete(legacy)
                    }
                }

                // 用实际入包的资源路径替换全类路径扫描，包含依赖提供的字体和图标。
                val runtime = metadata.resolve("nucleus.graalvm-runtime/reachability-metadata.json")
                if (Files.exists(runtime)) {
                    val data = JsonSlurper().parseText(Files.readString(runtime)) as Map<*, *>
                    val resources = data["resources"] as? List<*> ?: return@use
                    val extensions = listOf("svg", "ttf", "otf").filter {
                        mapOf("glob" to "**/*.$it") in resources
                    }
                    if (extensions.isEmpty()) return@use
                    val broad = extensions.map { mapOf("glob" to "**/*.$it") }
                    val paths = Files.walk(jar.getPath("/")).use { files ->
                        files.filter { Files.isRegularFile(it) }
                            .map { it.toString().removePrefix("/") }
                            .filter { it.substringAfterLast('.', "") in extensions }
                            .sorted().toList()
                    }
                    val precise = resources.filterNot { it in broad } + paths.map { mapOf("glob" to it) }
                    Files.writeString(runtime, JsonOutput.toJson(data + ("resources" to precise)))
                }
            }
        }
    }

    tasks.register<Exec>("packageInnoSetup") {
        group = "distribution"
        description = "Build the Windows x64 Native Image installer"
        dependsOn("createGraalvmNativeDistributable")
        workingDir(rootProject.projectDir)
        commandLine(
            "powershell.exe",
            "-NoProfile",
            "-ExecutionPolicy",
            "Bypass",
            "-File",
            rootProject.file(".github/scripts/build-windows-installer.ps1").absolutePath,
            "-AppImage",
            layout.buildDirectory.dir("compose/binaries/main/graalvm-app/CopyMangaNeo").get().asFile.absolutePath,
            "-AppVersion",
            rootProject.extra["copyMangaVersionName"] as String,
            "-ArtifactVersion",
            rootProject.extra["copyMangaBuildVersionName"] as String,
            "-Architecture",
            "x64",
            "-Runtime",
            "native",
            "-OutputDirectory",
            layout.buildDirectory.dir("installer").get().asFile.absolutePath
        )
    }

    // 与安装程序复用同一次 Native Image 构建，完整保留运行库和资源。
    tasks.register<Exec>("packageWindowsPortableZip") {
        group = "distribution"
        description = "Build the Windows x64 native portable ZIP"
        dependsOn("createGraalvmNativeDistributable")
        workingDir(rootProject.projectDir)
        commandLine(
            "powershell.exe",
            "-NoProfile",
            "-ExecutionPolicy",
            "Bypass",
            "-File",
            rootProject.file(".github/scripts/build-windows-portable.ps1").absolutePath,
            "-AppImage",
            layout.buildDirectory.dir("compose/binaries/main/graalvm-app/CopyMangaNeo").get().asFile.absolutePath,
            "-AppVersion",
            rootProject.extra["copyMangaVersionName"] as String,
            "-ArtifactVersion",
            rootProject.extra["copyMangaBuildVersionName"] as String,
            "-Architecture",
            "x64",
            "-OutputDirectory",
            layout.buildDirectory.dir("installer").get().asFile.absolutePath
        )
    }
}
