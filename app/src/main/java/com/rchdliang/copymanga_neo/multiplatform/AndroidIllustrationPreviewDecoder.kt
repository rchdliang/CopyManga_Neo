package com.rchdliang.copymanga_neo.multiplatform

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.core.util.component1
import androidx.core.util.component2
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.request.maxBitmapSize
import coil3.size.Dimension
import com.rchdliang.copymanga_neo.multiplatform.ui.components.CoverImageQuality
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal val androidIllustrationPreviewQuality =
    CoverImageQuality(AndroidIllustrationPreviewDecoder, "android-illustration-multistep-v1")

@OptIn(ExperimentalCoilApi::class)
private object AndroidIllustrationPreviewDecoder : Decoder.Factory {
    // Keep only one working bitmap (up to six megapixels) plus its scaling buffers in flight.
    private const val MAX_WORKING_PIXELS = 6 * 1024 * 1024
    private val permit = Semaphore(1)

    override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? {
        val width = (options.size.width as? Dimension.Pixels)?.px ?: return null
        val height = (options.size.height as? Dimension.Pixels)?.px ?: return null
        return Decoder {
            permit.withPermit {
                val source = ImageDecoder.createSource(result.source.file().toFile())
                var sampled = false
                var bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val (sourceWidth, sourceHeight) = info.size
                    val pixels = sourceWidth.toLong() * sourceHeight
                    if (pixels > MAX_WORKING_PIXELS) {
                        val factor = sqrt(MAX_WORKING_PIXELS.toDouble() / pixels)
                        decoder.setTargetSize(
                            (sourceWidth * factor).roundToInt().coerceAtLeast(1),
                            (sourceHeight * factor).roundToInt().coerceAtLeast(1),
                        )
                        sampled = true
                    }
                }
                val scale = DecodeUtils.computeSizeMultiplier(
                    bitmap.width, bitmap.height, width, height, options.scale, options.maxBitmapSize,
                ).coerceAtMost(1.0)
                val outWidth = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
                val outHeight = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
                try {
                    while (bitmap.width != outWidth || bitmap.height != outHeight) {
                        currentCoroutineContext().ensureActive()
                        // A bilinear tap covers at most 2 x 2 pixels. Never skip a halving pass.
                        val nextWidth = maxOf(outWidth, (bitmap.width + 1) / 2)
                        val nextHeight = maxOf(outHeight, (bitmap.height + 1) / 2)
                        val previous = bitmap
                        bitmap = Bitmap.createScaledBitmap(previous, nextWidth, nextHeight, true)
                        previous.recycle()
                        sampled = true
                    }
                    DecodeResult(bitmap.asImage(), sampled)
                } catch (error: Throwable) {
                    bitmap.recycle()
                    throw error
                }
            }
        }
    }
}
