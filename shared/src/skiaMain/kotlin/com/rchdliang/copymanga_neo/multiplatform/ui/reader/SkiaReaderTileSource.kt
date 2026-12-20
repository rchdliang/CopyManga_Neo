package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import com.rchdliang.copymanga_neo.util.bestEffort

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.Buffer
import okio.FileSystem
import okio.Path
import okio.SYSTEM
import okio.buffer
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.impl.use

private const val MAX_ENCODED_IMAGE_BYTES = 64L * 1024L * 1024L

internal fun openSkiaReaderTileSource(
    path: Path,
    maxCachedRasterPixels: Long,
): ReaderTileSource? {
    val fs = FileSystem.SYSTEM
    val metadata = fs.metadataOrNull(path) ?: return null
    if (!metadata.isRegularFile) return null
    val bytes = try {
        val input = fs.source(path).buffer()
        try {
            val output = Buffer()
            try {
                while (true) {
                    val count = input.read(output, minOf(8192L, MAX_ENCODED_IMAGE_BYTES + 1 - output.size))
                    if (count < 0) break
                    if (output.size > MAX_ENCODED_IMAGE_BYTES) return null
                }
                output.readByteArray()
            } finally {
                output.clear()
            }
        } finally {
            input.close()
        }
    } catch (_: Throwable) {
        return null
    }
    val encoded = try {
        Image.makeFromEncoded(bytes)
    } catch (_: Throwable) {
        return null
    }
    if (encoded.width <= 0 || encoded.height <= 0) {
        bestEffort { encoded.close() }
        return null
    }
    return SkiaReaderTileSource(encoded, maxCachedRasterPixels)
}

private val tileDownsampling = FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)

private fun skiaTileSampling(
    srcWidth: Int,
    srcHeight: Int,
    dstWidth: Int,
    dstHeight: Int,
): SamplingMode {
    val twiceWidth = dstWidth * 2L
    val twiceHeight = dstHeight * 2L
    return when {
        dstWidth >= srcWidth && dstHeight >= srcHeight -> SamplingMode.LINEAR
        twiceWidth == srcWidth.toLong() && twiceHeight == srcHeight.toLong() -> SamplingMode.LINEAR
        twiceWidth < srcWidth || twiceHeight < srcHeight -> tileDownsampling
        else -> SamplingMode.MITCHELL
    }
}

private class SkiaReaderTileSource(
    encoded: Image,
    private val maxCachedRasterPixels: Long,
) : ReaderTileSource {
    override val sourceWidth: Int = encoded.width
    override val sourceHeight: Int = encoded.height

    private var encodedImage: Image? = encoded
    private var rasterImage: Image? = null
    private var rasterBitmap: Bitmap? = null
    private var closed = false

    private fun resolveDrawingImage(): Image? {
        if (closed) return null
        rasterImage?.let { return it }
        val encoded = encodedImage ?: return null
        val totalPixels = sourceWidth.toLong() * sourceHeight.toLong()
        if (totalPixels <= maxCachedRasterPixels) {
            val bitmap = Bitmap()
            try {
                if (bitmap.allocN32Pixels(sourceWidth, sourceHeight)) {
                    Canvas(bitmap).use { canvas ->
                        canvas.drawImage(encoded, 0f, 0f)
                    }
                    bitmap.setImmutable()
                    val image = Image.makeFromBitmap(bitmap)
                    rasterBitmap = bitmap
                    rasterImage = image
                    encodedImage = null
                    bestEffort { encoded.close() }
                    return image
                } else {
                    bitmap.close()
                }
            } catch (_: Throwable) {
                bitmap.close()
            }
        }
        return encoded
    }

    override suspend fun decodeTile(
        srcLeft: Int,
        srcTop: Int,
        srcRight: Int,
        srcBottom: Int,
        targetWidth: Int,
        targetHeight: Int,
    ): ImageBitmap? {
        currentCoroutineContext().ensureActive()
        val source = resolveDrawingImage() ?: return null
        currentCoroutineContext().ensureActive()

        val regionW = (srcRight - srcLeft).coerceAtLeast(1)
        val regionH = (srcBottom - srcTop).coerceAtLeast(1)
        val outW = targetWidth.coerceAtLeast(1)
        val outH = targetHeight.coerceAtLeast(1)

        val tileBitmap = Bitmap()
        try {
            if (!tileBitmap.allocN32Pixels(outW, outH)) {
                tileBitmap.close()
                return null
            }
            Canvas(tileBitmap).use { canvas ->
                canvas.drawImageRect(
                    source,
                    srcLeft.toFloat(),
                    srcTop.toFloat(),
                    srcRight.toFloat(),
                    srcBottom.toFloat(),
                    0f,
                    0f,
                    outW.toFloat(),
                    outH.toFloat(),
                    skiaTileSampling(regionW, regionH, outW, outH),
                    null,
                    false,
                )
            }
            currentCoroutineContext().ensureActive()
            tileBitmap.setImmutable()
            return tileBitmap.asComposeImageBitmap()
        } catch (error: Throwable) {
            tileBitmap.close()
            throw error
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        bestEffort { rasterImage?.close() }
        rasterImage = null
        bestEffort { rasterBitmap?.close() }
        rasterBitmap = null
        bestEffort { encodedImage?.close() }
        encodedImage = null
    }
}
