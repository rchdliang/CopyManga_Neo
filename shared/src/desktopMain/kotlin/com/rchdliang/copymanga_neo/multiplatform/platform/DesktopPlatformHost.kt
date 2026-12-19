package com.rchdliang.copymanga_neo.multiplatform.platform

import com.rchdliang.copymanga_neo.multiplatform.ui.components.skiaCoverImageQuality
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rchdliang.copymanga_neo.data.export.portable.DesktopExportDestinations
import com.rchdliang.copymanga_neo.domain.model.ComicExportLocation
import com.rchdliang.copymanga_neo.domain.model.ReaderExportImage
import com.rchdliang.copymanga_neo.domain.repository.NetworkLogRepository
import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiBackDispatcher
import com.rchdliang.copymanga_neo.multiplatform.ui.components.UiPlatform
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalClipboard
import com.rchdliang.copymanga_neo.multiplatform.ui.components.ProvideWindowsWindowInput
import com.rchdliang.copymanga_neo.multiplatform.ui.components.WindowsTextClipboard
import com.rchdliang.copymanga_neo.multiplatform.ui.downloads.DownloadNotificationPlatform
import com.rchdliang.copymanga_neo.multiplatform.ui.export.ComicExportPlatform
import com.rchdliang.copymanga_neo.multiplatform.ui.novel.NovelReaderPlatform
import com.rchdliang.copymanga_neo.multiplatform.ui.profile.ProfilePlatform
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.DesktopReaderKeyboard
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.ReaderPlatform
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.ReaderImageSaveTarget
import com.rchdliang.copymanga_neo.multiplatform.ui.reader.ScreenOrientationSetting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest
import java.awt.Component
import java.awt.GraphicsEnvironment
import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.StringReader
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.AtomicMoveNotSupportedException
import java.time.Instant
import java.time.ZoneId
import com.rchdliang.copymanga_neo.domain.repository.BackupInput
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import javax.swing.filechooser.FileNameExtensionFilter
import javax.swing.text.MutableAttributeSet
import javax.swing.text.html.HTML
import javax.swing.text.html.HTMLEditorKit
import javax.swing.text.html.parser.ParserDelegator

/**
 * 桌面系统能力；Tao 下的 macOS 对话框与剪贴板直接调用 Cocoa。
 * Failures remain failures in Result.
 * Desktop clipboards cannot universally disable history/previews of sensitive text.
 */
class DesktopPlatformHost(
    private val owner: Component? = null,
    private val windowPolicy: DesktopWindowPolicy? = null,
    private val locale: Locale = Locale.getDefault(),
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val nativeWindowHandle: (() -> Long)? = null,
    private val nativeUiDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Swing,
    private val nativeFileDialogs: Boolean = false,
    override val backDispatcher: UiBackDispatcher = UiBackDispatcher(),
) : UiPlatform, ReaderPlatform, DesktopReaderKeyboard, NovelReaderPlatform, ComicExportPlatform,
    ProfilePlatform, DownloadNotificationPlatform {
    private val macOS = System.getProperty("os.name").startsWith("Mac", true)
    private val windowsClipboardOwner = nativeWindowHandle?.takeIf { System.getProperty("os.name").startsWith("Windows", true) }
    private val headlessDesktop get() = nativeWindowHandle == null && GraphicsEnvironment.isHeadless()
    override val appReleaseTarget = desktopAppReleaseTarget(System.getProperty("os.name"), System.getProperty("os.arch"))
    override val imageQuality = if (System.getProperty("os.name").startsWith("Windows", true))
        com.rchdliang.copymanga_neo.multiplatform.ui.reader.windowsReaderImageQuality else null

    override val ctrlWheelPinchStepsPerDoubling = desktopCtrlWheelPinchStepsPerDoubling(
        System.getProperty("os.name"), nativeWindowHandle != null)

    override val coverImageQuality = skiaCoverImageQuality

    override val notificationSettingsUnavailableReason: String?
        get() = desktopNotificationSettingsUnavailableReason(
            System.getProperty("os.name"), headlessDesktop)
    override fun batteryStatuses() = desktopReaderBatteryStatuses()
    private val pendingToasts = Channel<String>(Channel.BUFFERED)
    override val toastMessages = pendingToasts.receiveAsFlow()
    private val mutableWarnings = MutableStateFlow<List<String>>(emptyList())
    /** Hosts should surface these capability warnings once, rather than promising unavailable OS effects. */
    val capabilityWarnings: StateFlow<List<String>> = mutableWarnings

    private fun warn(message: String) {
        if (message !in mutableWarnings.value) mutableWarnings.value = mutableWarnings.value + message
    }

    @Composable
    override fun ImmersiveEffect(orientation: ScreenOrientationSetting?) {
        // Reading orientation and immersive system bars are mobile concerns.
        // Desktop fullscreen is explicitly controlled by the window's F11 shortcut.
    }

    @Composable
    override fun KeepScreenOnEffect(enabled: Boolean) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(windowPolicy, lifecycle, enabled) {
            // Collect below STARTED too: pausing/minimizing must promptly cancel the active lease.
            lifecycle.currentStateFlow.collectLatest { state ->
                if (desktopKeepAwakeAllowed(enabled, state)) withContext(Dispatchers.IO) {
                    holdDesktopKeepAwakeLease(
                        acquire = { windowPolicy?.acquireKeepAwake() ?: DesktopAwakeInhibitor.acquire() },
                        warning = ::warn)
                }
            }
        }
    }

    @Composable
    override fun ReaderWindow(keepScreenOn: Boolean, controlsVisible: Boolean, lightBars: Boolean) {
        KeepScreenOnEffect(keepScreenOn)
    }

    override fun formatDate(epochMilliseconds: Long): String =
        DateTimeFormatter.ofPattern("yyyy-MM-dd", locale).withZone(zone)
            .format(Instant.ofEpochMilli(epochMilliseconds))
    override fun formatLineHeight(value: Float): String = String.format(locale, "%.2f 倍", value)
    override val supportsNovelKeyboardNavigation = true
    override val supportsSystemFonts = true
    override suspend fun systemFonts() = com.rchdliang.copymanga_neo.multiplatform.ui.novel.DesktopNovelFonts.list()
    override fun systemFontFamily(id: String, weight: Int) =
        com.rchdliang.copymanga_neo.multiplatform.ui.novel.DesktopNovelFonts.family(id, weight)

    override fun plainTextFromHtml(html: String): String {
        val result = StringBuilder()
        var hidden = 0
        val paragraphTags = setOf(HTML.Tag.P, HTML.Tag.DIV, HTML.Tag.H1, HTML.Tag.H2, HTML.Tag.H3,
            HTML.Tag.H4, HTML.Tag.H5, HTML.Tag.H6, HTML.Tag.BLOCKQUOTE)
        fun newline(count: Int) {
            if (result.isEmpty()) return
            val existing = result.reversed().takeWhile { it == '\n' }.length
            repeat((count - existing).coerceAtLeast(0)) { result.append('\n') }
        }
        ParserDelegator().parse(StringReader(html), object : HTMLEditorKit.ParserCallback() {
            override fun handleText(data: CharArray, pos: Int) { if (hidden == 0) result.append(data) }
            override fun handleStartTag(tag: HTML.Tag, attributes: MutableAttributeSet, pos: Int) {
                if (tag == HTML.Tag.SCRIPT || tag == HTML.Tag.STYLE) hidden++
                if (hidden == 0 && tag in paragraphTags) newline(2)
                if (hidden == 0 && tag == HTML.Tag.LI) newline(1)
            }
            override fun handleEndTag(tag: HTML.Tag, pos: Int) {
                if (tag == HTML.Tag.SCRIPT || tag == HTML.Tag.STYLE) hidden = (hidden - 1).coerceAtLeast(0)
                if (hidden == 0 && tag in paragraphTags) newline(2)
                if (hidden == 0 && tag == HTML.Tag.LI) newline(1)
            }
            override fun handleSimpleTag(tag: HTML.Tag, attributes: MutableAttributeSet, pos: Int) {
                if (hidden == 0 && tag == HTML.Tag.BR) result.append('\n')
            }
        }, true)
        return result.toString()
    }

    override suspend fun shareText(title: String, text: String): Result<Unit> = result {
        when {
            macOS -> withContext(nativeUiDispatcher) { MacClipboard.put(text.toByteArray(Charsets.UTF_8), "public.utf8-plain-text") }
            windowsClipboardOwner != null -> withContext(nativeUiDispatcher) { copyWindowsText(windowsClipboardOwner(), text) }
            else -> withContext(Dispatchers.Swing) {
                requireGui()
                currentCoroutineContext().ensureActive()
                Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
            }
        }
        pendingToasts.trySend("链接已复制到剪贴板")
    }

    @Composable
    fun ProvideWindowInput(content: @Composable () -> Unit) {
        val owner = windowsClipboardOwner
        if (owner == null) {
            content()
            return
        }
        val inherited = LocalClipboard.current
        val clipboard = remember(this, inherited) {
            WindowsTextClipboard(inherited, ::readClipboardText, { text ->
                withContext(nativeUiDispatcher) {
                    if (text == null) clearWindowsClipboard(owner()) else copyWindowsText(owner(), text)
                }
            }, ::windowsClipboardSequence, ::windowsClipboardHasText, ::warn)
        }
        ProvideWindowsWindowInput(clipboard, content)
    }

    override suspend fun readClipboardText(): Result<String?> = result {
        if (macOS) return@result withContext(nativeUiDispatcher) { MacClipboard.text() }
        if (windowsClipboardOwner != null) return@result withContext(nativeUiDispatcher) { readWindowsText(windowsClipboardOwner()) }
        withContext(Dispatchers.Swing) {
            requireGui()
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            if (clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor)) clipboard.getData(DataFlavor.stringFlavor) as? String else null
        }
    }
    override suspend fun copySensitiveText(label: String, text: String): Result<Unit> = result {
        if (macOS) {
            withContext(nativeUiDispatcher) {
                MacClipboard.put(text.toByteArray(Charsets.UTF_8), "public.utf8-plain-text", sensitive = true)
            }
            warn("已请求 macOS 将此剪贴板内容标记为敏感且临时；其他应用仍可能读取，请使用后及时清除")
            return@result
        }
        withContext(if (nativeWindowHandle != null) nativeUiDispatcher else Dispatchers.Swing) {
            if (System.getProperty("os.name").startsWith("Windows", true)) {
                // Tao provides its own HWND even when GraalVM runs AWT in headless mode.
                if (nativeWindowHandle != null) copyWindowsSensitiveText(nativeWindowHandle.invoke(), text)
                else copyWindowsSensitiveText(owner, text)
                warn("已请求 Windows 不记录或同步此剪贴板内容；其他应用仍可能读取，请使用后及时清除")
            } else {
                requireGui()
                Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
                warn("桌面剪贴板无法保证隐藏敏感内容预览或阻止系统剪贴板历史，请使用后及时清除")
            }
        }
    }

    override val imageSaveTarget get() = ReaderImageSaveTarget.PICTURES

    override suspend fun chooseImageDestination(image: ReaderExportImage): Result<String?> =
        createDocument(image.displayName, image.mimeType)

    override suspend fun shareImage(image: ReaderExportImage): Result<Unit> = result {
        val picture = withContext(Dispatchers.IO) {
            val context = currentCoroutineContext()
            readDesktopClipboardImage(path(image.filePath)) { context.ensureActive() }
        }
        var published = false
        try {
            if (windowsClipboardOwner != null) {
                val dib = withContext(Dispatchers.IO) { windowsClipboardDib(picture.image) }
                withContext(nativeUiDispatcher) { copyWindowsImage(windowsClipboardOwner(), dib) }
            } else if (macOS) {
                val png = withContext(Dispatchers.IO) {
                    java.io.ByteArrayOutputStream().use { output ->
                        check(javax.imageio.ImageIO.write(picture.image, "png", output)) { "图片无法转换为 PNG" }
                        output.toByteArray()
                    }
                }
                withContext(nativeUiDispatcher) {
                    currentCoroutineContext().ensureActive()
                    MacClipboard.put(png, "public.png")
                }
            } else {
                withContext(Dispatchers.Swing) {
                    requireGui()
                    currentCoroutineContext().ensureActive()
                    Toolkit.getDefaultToolkit().systemClipboard.setContents(ImageTransferable(picture.image), null)
                    published = true // Clipboard owns the raster from here; do not flush it on return.
                }
            }
            pendingToasts.trySend(if (picture.firstFrameOnly)
                "图片首帧已复制到剪贴板；保存原图可保留动画" else "图片已复制到剪贴板")
        } finally { if (!published) picture.image.flush() }
    }

    override suspend fun openDocument(mimeTypes: List<String>): Result<String?> = result {
        if (nativeFileDialogs) return@result nativeDialog("open", "", mimeTypes, false)
        withContext(Dispatchers.Swing) {
            requireGui()
            val chooser = JFileChooser().apply { configureMimeTypes(mimeTypes); dialogTitle = "选择文件" }
            if (chooser.showOpenDialog(owner) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.toPath().toAbsolutePath().toString() else null
        }
    }

    override suspend fun createDocument(name: String, mimeType: String): Result<String?> = result {
        if (nativeFileDialogs) return@result nativeDialog("save", name, listOf(mimeType), false)
        withContext(Dispatchers.Swing) { chooseDestination(name, listOf(mimeType), false) }
    }
    override suspend fun pickDestination(location: ComicExportLocation): Result<String?> = result {
        if (nativeFileDialogs) return@result nativeDialog(
            if (location.directory) "folder" else "save", location.name, listOf(location.mimeType), !location.directory)
        withContext(Dispatchers.Swing) { chooseDestination(location.name, listOf(location.mimeType), location.directory, archive = !location.directory) }
    }

    override suspend fun openExportLocation(state: com.rchdliang.copymanga_neo.domain.model.ComicExportState): Result<Unit> = result {
        val targetPath = when {
            state.directory -> path(state.destination)
            state.outputs.size == 1 -> path(state.outputs.first().uri)
            else -> path(state.destination)
        }
        revealInFileManager(targetPath, selectFile = !state.directory)
    }

    private suspend fun nativeDialog(kind: String, name: String, mimeTypes: List<String>, archive: Boolean): String? {
        if (macOS) return MacFileDialogs.choose(kind, name, mimeTypes, archive)
        val handle = withContext(nativeUiDispatcher) { requireNotNull(nativeWindowHandle).invoke() }
        return WindowsFileDialogs.choose(handle, kind, name, mimeTypes, archive)
    }

    private fun chooseDestination(name: String, mimeTypes: List<String>, directory: Boolean, archive: Boolean = false): String? {
        requireGui()
        val chooser = JFileChooser().apply {
            dialogTitle = if (directory) "选择导出文件夹" else "保存文件"
            fileSelectionMode = if (directory) JFileChooser.DIRECTORIES_ONLY else JFileChooser.FILES_ONLY
            if (!directory) { selectedFile = java.io.File(name.substringAfterLast('/').substringAfterLast('\\')); configureMimeTypes(mimeTypes) }
        }
        while (chooser.showSaveDialog(owner) == JFileChooser.APPROVE_OPTION) {
            val selected = chooser.selectedFile.toPath().toAbsolutePath()
            if (directory) { require(Files.isDirectory(selected)) { "请选择已存在的文件夹" }; return selected.toString() }
            val target = resolveDesktopSavePath(selected, name)
            val reservation = if (archive) DesktopExportDestinations.capture(target) else null
            if (Files.exists(target) && JOptionPane.showConfirmDialog(owner, "文件已存在，是否替换？", "确认替换",
                    JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) continue
            require(!Files.isDirectory(target)) { "目标是文件夹，无法写入文件" }
            reservation?.let(DesktopExportDestinations::approve)
            return target.toString()
        }
        return null
    }

    override suspend fun readDocument(reference: String, maxBytes: Int): Result<ByteArray> = result {
        require(maxBytes >= 0) { "读取大小不能为负数" }
        withContext(Dispatchers.IO) { Files.newInputStream(path(reference)).use { it.readNBytes(maxBytes) } }
    }
    override suspend fun writeDocument(reference: String, bytes: ByteArray): Result<Unit> = result {
        withContext(Dispatchers.IO) { atomicOutput(path(reference)) { Files.newOutputStream(it).use { out -> out.write(bytes) } } }
    }
    override suspend fun <T> readBackup(reference: String, consume: suspend (BackupInput) -> T): T =
        withContext(Dispatchers.IO) {
            Files.newInputStream(path(reference)).buffered().use { input -> consume(BackupInput { input.readNBytes(it) }) }
        }

    override suspend fun writeBackup(reference: String, produce: suspend (suspend (ByteArray) -> Unit) -> Unit) {
        withContext(Dispatchers.IO) {
            atomicOutput(path(reference)) { temporary ->
                Files.newOutputStream(temporary).buffered().use { output -> produce { output.write(it) } }
            }
        }
    }

    override suspend fun exportNetworkLog(reference: String, repository: NetworkLogRepository): Result<Unit> = result {
        withContext(Dispatchers.IO) {
            atomicOutput(path(reference)) { temporary ->
                Files.newOutputStream(temporary).buffered().use { repository.export(it).getOrThrow() }
            }
        }
    }

    override suspend fun shareLogFile(name: String, mimeType: String, bytes: ByteArray): Result<Unit> = result {
        val file = withContext(Dispatchers.IO) {
            prepareSharedLogPath(name).also { Files.write(it, bytes) }
        }
        revealInFileManager(file, selectFile = true)
        pendingToasts.trySend("日志已导出，已在文件管理器中打开")
    }

    override suspend fun shareNetworkLog(name: String, repository: NetworkLogRepository): Result<Unit> = result {
        val file = withContext(Dispatchers.IO) {
            prepareSharedLogPath(name).also { target ->
                Files.newOutputStream(target).buffered().use { repository.export(it).getOrThrow() }
            }
        }
        revealInFileManager(file, selectFile = true)
        pendingToasts.trySend("日志已导出，已在文件管理器中打开")
    }

    private fun prepareSharedLogPath(name: String): Path {
        val dir = Path.of(System.getProperty("java.io.tmpdir"), "copymanga-logs")
        Files.createDirectories(dir)
        val safeName = name.substringAfterLast('/').substringAfterLast('\\').ifBlank { "CopyManga-log.jsonl" }
        return dir.resolve(safeName)
    }

    private suspend fun revealInFileManager(target: Path, selectFile: Boolean) {
        withContext(Dispatchers.IO) {
            val absolute = target.toAbsolutePath()
            val exists = Files.exists(absolute)
            val dir = if (Files.isDirectory(absolute)) absolute else absolute.parent
            val isWindows = System.getProperty("os.name").orEmpty().lowercase().contains("win")
            when {
                isWindows && selectFile && exists && !Files.isDirectory(absolute) -> {
                    ProcessBuilder("explorer.exe", "/select,${absolute}").start()
                }
                macOS && selectFile && exists && !Files.isDirectory(absolute) -> {
                    ProcessBuilder("open", "-R", absolute.toString()).start()
                }
                dir != null && Files.isDirectory(dir) && java.awt.Desktop.isDesktopSupported() &&
                    java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.OPEN) -> {
                    java.awt.Desktop.getDesktop().open(dir.toFile())
                }
                else -> error("无法打开文件管理器")
            }
        }
    }
    override suspend fun pickAvatarJpeg(): Result<ByteArray?> = result {
        val selected = openDocument(listOf("image/jpeg", "image/png", "image/gif", "image/bmp", "image/webp")).getOrThrow()
            ?: return@result null
        withContext(Dispatchers.IO) {
            val bytes = Files.newInputStream(path(selected)).use { it.readNBytes(10 * 1024 * 1024 + 1) }
            require(bytes.size <= 10 * 1024 * 1024) { "头像原图不能超过10MiB" }
            val context = currentCoroutineContext()
            DesktopAvatarEncoder.jpeg(bytes) { context.ensureActive() }
        }
    }
    override suspend fun requestDownloadNotificationPermissionOnce() {
        // AWT desktop notifications have no runtime permission prompt. This does not claim a notification was sent.
    }
    override suspend fun openNotificationSettings(): Result<Unit> = result {
        openDesktopNotificationSettings(System.getProperty("os.name"), headlessDesktop)
    }

    private fun requireGui() { check(!GraphicsEnvironment.isHeadless()) { "当前环境没有可用的图形桌面" } }
    private fun path(reference: String): Path = if (reference.startsWith("file:", true)) Path.of(URI(reference)) else Path.of(reference)
    private suspend fun atomicOutput(destination: Path, write: suspend (Path) -> Unit) {
        val absolute = destination.toAbsolutePath()
        val parent = requireNotNull(absolute.parent) { "保存路径没有父文件夹" }
        require(Files.isDirectory(parent)) { "保存文件夹不存在" }
        val temporary = Files.createTempFile(parent, ".copymanga-", ".tmp")
        try {
            write(temporary)
            currentCoroutineContext().ensureActive()
            try { Files.move(temporary, absolute, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) }
            catch (unsupported: AtomicMoveNotSupportedException) {
                if (Files.exists(absolute)) throw unsupported
                Files.move(temporary, absolute)
            }
        } finally { Files.deleteIfExists(temporary) }
    }
    private fun JFileChooser.configureMimeTypes(types: List<String>) {
        val extensions = types.flatMap { type -> when (type) {
            "application/json" -> listOf("json")
            "text/plain" -> listOf("txt", "log")
            "application/zip" -> listOf("zip")
            "application/vnd.comicbook+zip" -> listOf("cbz")
            "image/jpeg" -> listOf("jpg", "jpeg")
            "image/png" -> listOf("png")
            "image/gif" -> listOf("gif")
            "image/bmp" -> listOf("bmp")
            "image/webp" -> listOf("webp")
            "image/*" -> listOf("jpg", "jpeg", "png", "gif", "bmp", "webp")
            else -> emptyList()
        } }.distinct()
        if (extensions.isNotEmpty()) fileFilter = FileNameExtensionFilter(extensions.joinToString(", "), *extensions.toTypedArray())
    }
}

private class ImageTransferable(private val image: Image) : Transferable {
    override fun getTransferDataFlavors() = arrayOf(DataFlavor.imageFlavor)
    override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.imageFlavor
    override fun getTransferData(flavor: DataFlavor): Any = if (isDataFlavorSupported(flavor)) image else throw UnsupportedFlavorException(flavor)
}
private suspend fun <T> result(block: suspend () -> T): Result<T> = try { Result.success(block()) }
catch (cancelled: CancellationException) { throw cancelled }
catch (error: Exception) { Result.failure(error) }
