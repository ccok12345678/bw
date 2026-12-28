package studio.bw.camera

import android.graphics.Bitmap
import android.graphics.Color
import android.content.res.Configuration
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class RenderTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun grayscaleAcrossTilesAndRotation() {
        val src = Bitmap.createBitmap(1031, 35, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.RED)
        src.setPixel(1023, 0, Color.GREEN)
        src.setPixel(1024, 0, Color.BLUE)
        for (angle in listOf(0, 90, 180, 270)) for (mirror in listOf(false, true)) {
            val frame = Crop(rotation = angle).frame(src.width, src.height, mirror)
            val result = render(context.resources, src, frame, Recipe())
            for (y in 0 until result.height) for (x in 0 until result.width) {
                val p = frame.at((x + .5f) / result.width, (y + .5f) / result.height)
                val input = src.getPixel((p.x * src.width).toInt(), (p.y * src.height).toInt())
                val expected = when (input) { Color.RED -> 54; Color.BLUE -> 18; else -> 182 }
                val color = result.getPixel(x, y)
                assertEquals(Color.red(color), Color.green(color))
                assertEquals(Color.red(color), Color.blue(color))
                assertTrue(abs(Color.red(color) - expected) <= 1)
            }
            result.recycle()
        }
    }

    @Test fun sharpnessUsesTheNextTile() {
        val src = Bitmap.createBitmap(1030, 10, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.rgb(128, 128, 128))
        src.setPixel(1024, 5, Color.WHITE)
        val result = render(context.resources, src, Crop().frame(1030, 10),
            Recipe().with(Adjust.SHARPNESS, 100f))
        assertEquals(Color.red(result.getPixel(1023, 5)), Color.red(result.getPixel(1025, 5)))
        assertTrue(Color.red(result.getPixel(1023, 5)) < 110)
    }

    @Test fun resourceFallback() {
        fun filter(tag: String) = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        ).getString(R.string.filter)
        assertEquals("Filters", filter("en"))
        assertEquals("濾鏡", filter("zh-Hant"))
        assertEquals("濾鏡", filter("zh-TW"))
    }
}
