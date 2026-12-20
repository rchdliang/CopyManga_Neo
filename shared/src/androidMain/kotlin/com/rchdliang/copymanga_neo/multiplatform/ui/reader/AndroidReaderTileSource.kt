package com.rchdliang.copymanga_neo.multiplatform.ui.reader

import com.rchdliang.copymanga_neo.util.bestEffort

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.Path
import java.io.File

internal actual fun openReaderTileSource(path: Path): ReaderTileSource? {
    val file = File(path.toString())
    if (!file.isFile) return null
    val pfd = try {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    } catch (_: Throwable) {
        return null
    }
    val decoder = try {
        BitmapRegionDecoder.newInstance(pfd)
    } catch (_: Throwable) {
        bestEffort { pfd.close() }
        return null
    }
    if (decoder.width <= 0 || decoder.height <= 0) {
        bestEffort { decoder.recycle() }
        bestEffort { pfd.close() }
        return null
    }
    return AndroidReaderTileSource(pfd, decoder)
}

private class AndroidReaderTileSource(
    private val pfd: ParcelFileDescriptor,
    private val decoder: BitmapRegionDecoder,
) : ReaderTileSource {
    override val sourceWidth: Int = decoder.width
    override val sourceHeight: Int = decoder.height

    @Volatile
    private var closed = false
    private val lock = Any()

    override suspend fun decodeTile(
        srcLeft: Int,
        srcTop: Int,
        srcRight: Int,
        srcBottom: Int,
        targetWidth: Int,
        targetHeight: Int,
    ): ImageBitmap? {
        currentCoroutineContext().ensureActive()
        val regionW = (srcRight - srcLeft).coerceAtLeast(1)
        val regionH = (srcBottom - srcTop).coerceAtLeast(1)
        var inSampleSize = 1
        while (
            regionW / (inSampleSize * 2) >= targetWidth &&
            regionH / (inSampleSize * 2) >= targetHeight
        ) {
            inSampleSize *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = inSampleSize.coerceAtLeast(1)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        options.inSampleSize = inSampleSize
        var bitmap = synchronized(lock) {
            if (closed || decoder.isRecycled) return null
            decoder.decodeRegion(Rect(srcLeft, srcTop, srcRight, srcBottom), options)
        } ?: return null

        try {
            currentCoroutineContext().ensureActive()
            if (bitmap.width > targetWidth || bitmap.height > targetHeight) {
                while (bitmap.width > targetWidth || bitmap.height > targetHeight) {
                    currentCoroutineContext().ensureActive()
                    val nextWidth = if (bitmap.width > targetWidth) {
                        maxOf(targetWidth, (bitmap.width + 1) / 2)
                    } else {
                        bitmap.width
                    }
                    val nextHeight = if (bitmap.height > targetHeight) {
                        maxOf(targetHeight, (bitmap.height + 1) / 2)
                    } else {
                        bitmap.height
                    }
                    if (nextWidth == bitmap.width && nextHeight == bitmap.height) break
                    val previous = bitmap
                    bitmap = Bitmap.createScaledBitmap(previous, nextWidth, nextHeight, true)
                    if (bitmap !== previous) previous.recycle()
                }
            }
            return bitmap.asImageBitmap()
        } catch (error: Throwable) {
            bitmap.recycle()
            throw error
        }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            bestEffort {
                if (!decoder.isRecycled) decoder.recycle()
            }
            bestEffort { pfd.close() }
        }
    }
}
