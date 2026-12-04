package com.rchdliang.copymanga_neo.multiplatform

import android.graphics.Bitmap
import android.graphics.Color
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.BitmapImage
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Scale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class AndroidIllustrationPreviewTest {
    @Test fun gridRetainsOnePixelLinesAtEightToOneReduction() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val quality = AndroidPlatformHost(context, SavedStateHandle()).illustrationPreviewQuality
        val file = File.createTempFile("illustration-grid-", ".png", context.cacheDir)
        val loader = ImageLoader.Builder(context).build()
        try {
            val source = Bitmap.createBitmap(4096, 1024, Bitmap.Config.ARGB_8888)
            try {
                val row = IntArray(source.width) { if (it % 8 == 0) Color.BLACK else Color.WHITE }
                for (y in 0 until source.height) source.setPixels(row, 0, row.size, 0, y, row.size, 1)
                file.outputStream().use { assertTrue(source.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                source.recycle()
            }
            val request = ImageRequest.Builder(context).data(file).size(512, 682).scale(Scale.FIT)
                .decoderFactory(quality.decoderFactory).build()
            val result = loader.execute(request) as SuccessResult
            val bitmap = (result.image as BitmapImage).bitmap
            assertEquals(512, bitmap.width)
            assertEquals(128, bitmap.height)
            // Seven white pixels and one black pixel average to 223, regardless of the stripe phase.
            for (x in 0 until bitmap.width) assertTrue(Color.red(bitmap.getPixel(x, 64)) in 222..224)
        } finally {
            loader.shutdown()
            file.delete()
        }
    }
}
