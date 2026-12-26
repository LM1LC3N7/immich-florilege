package co.milcent.immichtri

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** With SCREENSHOT_DIR set, the icon is also saved as launchers show it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconTest {
    @Test
    fun `the themed icon is a drawing, not a blot`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val size = 432
        val plain = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, size, size)
        icon.draw(Canvas(plain))
        val themed = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val drawing = icon.monochrome!!
        drawing.setBounds(0, 0, size, size)
        drawing.setTint(Color.rgb(47, 74, 125))
        drawing.draw(Canvas(themed))
        val pixels = IntArray(size * size)
        themed.getPixels(pixels, 0, size, 0, 0, size, size)
        val center = pixels.filterIndexed { i, _ -> i % size in 130..290 && i / size in 140..290 }
        val drawn = center.count { Color.alpha(it) > 128 }.toDouble() / center.size
        assertTrue("$drawn", drawn in 0.25..0.75)
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        for ((name, picture) in listOf("icone" to plain, "icone-theme" to themed)) {
            File(dir, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
