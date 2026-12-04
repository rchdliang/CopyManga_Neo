package com.rchdliang.copymanga_neo.multiplatform.ui.components

import kotlin.math.roundToInt
import coil3.size.Precision
import coil3.size.SizeResolver
import coil3.size.Size
import coil3.size.Dimension
import coil3.compose.ConstraintsSizeResolver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import coil3.compose.LocalPlatformContext
import coil3.decode.Decoder
import coil3.request.ImageRequest

/** 平台默认解码器的缩小滤镜不足时，由宿主提供替代实现。 */
class CoverImageQuality(val decoderFactory: Decoder.Factory, val cacheKey: String)

/** 使用系统解码器时，小图保留至多两倍像素供绘制过滤；具备多级过滤的解码器直接生成目标大小。 */
internal fun thumbnailDecodeSize(size: Size): Size {
    val width = (size.width as? Dimension.Pixels)?.px ?: return size
    val height = (size.height as? Dimension.Pixels)?.px ?: return size
    val longest = maxOf(width, height)
    if (longest >= 512) return size
    val factor = minOf(2.0, 512.0 / longest)
    return Size((width * factor).roundToInt(), (height * factor).roundToInt())
}

/** 保留请求选项、显式尺寸及原始磁盘缓存；不同采样策略分开缓存位图。 */
@Composable
internal fun coverImageModel(
    model: Any?,
    bounds: ConstraintsSizeResolver? = null,
    quality: CoverImageQuality? = LocalUiPlatform.current?.coverImageQuality,
): Any? {
    if (model == null) return null
    val context = LocalPlatformContext.current
    return remember(model, context, quality, bounds) {
        (if (model is ImageRequest) model.newBuilder(context) else ImageRequest.Builder(context).data(model))
            .apply {
                if (quality != null) decoderFactory(quality.decoderFactory)
                if (bounds != null && (model as? ImageRequest)?.defined?.sizeResolver == null) {
                    size(SizeResolver {
                        val measured = bounds.size()
                        if (quality == null) thumbnailDecodeSize(measured) else measured
                    })
                }
                if ((model as? ImageRequest)?.defined?.precision == null) precision(Precision.INEXACT)
            }
            .memoryCacheKeyExtra("cover_sampling", quality?.cacheKey ?: "platform-filtered-v1")
            .build()
    }
}
