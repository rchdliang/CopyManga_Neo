package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import androidx.compose.runtime.Composable
import coil3.ImageLoader
import okio.Path.Companion.toPath
import com.rchdliang.copymanga_neo.domain.model.ReaderExportImage
import com.rchdliang.copymanga_neo.multiplatform.ui.comments.CommentsViewModel

/** Reader OS effects are scoped and restored by each host when the reader leaves composition. */
interface ReaderPlatform {
    val imageSaveTarget: ReaderImageSaveTarget get() = ReaderImageSaveTarget.DEFAULT
    /** 仅在阅读状态栏可见时订阅，包含电量与实际充电状态。 */
    fun batteryStatuses(): kotlinx.coroutines.flow.Flow<ReaderBatteryStatus> =
        kotlinx.coroutines.flow.flowOf(ReaderBatteryStatus())

    /** 仅由需要修正图片采样的平台启用，其他平台保持原图片链路。 */
    val imageQuality: ReaderImageQuality? get() = null

    /** 原生窗口若把 Ctrl＋滚轮转换为捏合，提供其默认曲线的翻倍刻度数。 */
    val ctrlWheelPinchStepsPerDoubling: Float? get() = null

    /** Android: hide status bars and apply the per-comic orientation. Desktop: reader window policy. */
    @Composable
    fun ImmersiveEffect(orientation: ScreenOrientationSetting?)

    /** Restore the previous awake state on disposal; false must not override another screen's policy. */
    @Composable
    fun KeepScreenOnEffect(enabled: Boolean)

    /** Null is a user cancellation. Destination is an opaque platform handle understood by ReaderImageRepository. */
    suspend fun chooseImageDestination(image: ReaderExportImage): Result<String?>
    suspend fun shareImage(image: ReaderExportImage): Result<Unit>
}

/**
 * Application-scoped wiring, explicitly passed by the route host.
 * Factories must retain models per chapter for this reader route, and clear them with its ViewModelStore.
 * The image loader factory must retain request authentication, risk gates and the selected timeout.
 */
data class ReaderUiServices(
    val platform: ReaderPlatform,
    val imageLoader: (timeoutSeconds: Int) -> ImageLoader,
    val imageActions: ReaderImageActionsViewModel,
    val comments: ReaderCommentModels,
    // Modal open/close resets its model. Never share it with retained inline drafts.
    val modalComments: () -> CommentsViewModel
) {
    fun chapterComments(chapterId: String) = comments.chapter(chapterId)
    fun inlineComments(chapterId: String) = comments.inline(chapterId)
}

enum class ReaderImageSaveTarget(val label: String, val destination: String?) {
    DEFAULT("保存图片", null),
    ANDROID_ALBUM("保存到相册", "Pictures/CopyManga Neo"),
    PHOTOS("保存到相册", "系统照片图库"),
    PICTURES("保存到图片文件夹", "Pictures/CopyManga Neo"),
    BROWSER("保存图片", "使用浏览器的保存方式")
}

/** Keys are local to a reader route; the modal lifecycle must not clear inline drafts. */
internal object ReaderCommentModelKeys {
    const val modal = "reader-modal"
    fun inline(chapterId: String) = "reader-inline:$chapterId"
}

/** A Windows drive letter is a file path, not a URI scheme; preserve browser object/data URLs. */
fun readerImageData(source: String): Any {
    val windowsPath = Regex("^[A-Za-z]:[\\\\/]").containsMatchIn(source) || source.startsWith("\\\\")
    val uri = Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(source)
    return if (uri && !windowsPath) source else source.toPath()
}
