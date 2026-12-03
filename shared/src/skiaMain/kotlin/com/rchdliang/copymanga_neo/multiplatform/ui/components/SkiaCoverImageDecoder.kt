package com.rchdliang.copymanga_neo.multiplatform.ui.components

import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.request.maxBitmapSize
import coil3.size.Precision
import coil3.util.component1
import coil3.util.component2
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.use
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.impl.use

internal val skiaCoverImageQuality = CoverImageQuality(
    SkiaCoverImageDecoder.Factory,
    "skia-mipmap-v2",
)

// 大幅缩小时先从相邻 mip 层取样，避免单次双线性插值跳过整条细线。
private val downsampling = FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)

internal fun skiaImageSampling(
    image: Image,
    width: Int,
    height: Int,
    nearOriginal: SamplingMode = downsampling,
): SamplingMode {
    val twiceWidth = width * 2L
    val twiceHeight = height * 2L
    return when {
        width >= image.width && height >= image.height -> SamplingMode.LINEAR
        // Exactly half size: bilinear already averages every 2 x 2 source block.
        twiceWidth == image.width.toLong() && twiceHeight == image.height.toLong() -> SamplingMode.LINEAR
        twiceWidth < image.width || twiceHeight < image.height -> downsampling
        else -> nearOriginal
    }
}

/** 桌面和 iOS 的默认 Skia 解码会以最近邻缩小图片。 */
@OptIn(coil3.annotation.ExperimentalCoilApi::class)
internal class SkiaCoverImageDecoder(
    private val source: ImageSource,
    private val options: Options,
) : Decoder {
    override suspend fun decode(): DecodeResult {
        currentCoroutineContext().ensureActive()
        val bytes = source.source().use { it.readByteArray() }
        currentCoroutineContext().ensureActive()
        return Image.makeFromEncoded(bytes).use { image ->
            val (width, height) = DecodeUtils.computeDstSize(
                image.width, image.height, options.size, options.scale, options.maxBitmapSize,
            )
            var multiplier = DecodeUtils.computeSizeMultiplier(
                image.width, image.height, width, height, options.scale, options.maxBitmapSize,
            )
            if (options.precision == Precision.INEXACT) multiplier = multiplier.coerceAtMost(1.0)
            val outWidth = (image.width * multiplier).toInt().coerceAtLeast(1)
            val outHeight = (image.height * multiplier).toInt().coerceAtLeast(1)
            val bitmap = Bitmap()
            try {
                check(bitmap.allocN32Pixels(outWidth, outHeight)) { "无法分配封面图片内存" }
                Canvas(bitmap).use { canvas ->
                    canvas.drawImageRect(
                        image, 0f, 0f, image.width.toFloat(), image.height.toFloat(),
                        0f, 0f, outWidth.toFloat(), outHeight.toFloat(), skiaImageSampling(image, outWidth, outHeight), null, false,
                    )
                }
                currentCoroutineContext().ensureActive()
                bitmap.setImmutable()
                DecodeResult(bitmap.asImage(), outWidth < image.width || outHeight < image.height)
            } catch (error: Throwable) {
                bitmap.close()
                throw error
            }
        }
    }

    object Factory : Decoder.Factory {
        override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder =
            SkiaCoverImageDecoder(result.source, options)
    }
}
