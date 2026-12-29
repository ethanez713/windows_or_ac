package com.acwindows

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws the launcher icon under a round mask, large and at its real size, then its themed layer, into ACW_SHOTS. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconShots {
    @Test fun draw() {
        val out = System.getenv("ACW_SHOTS")
        assumeTrue(out != null)
        val icon = RuntimeEnvironment.getApplication().getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val sheet = Bitmap.createBitmap(1100, 480, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet).apply { drawColor(Color.rgb(90, 110, 130)) }
        fun masked(left: Int, size: Int, draw: (Int) -> Unit) {
            canvas.save()
            canvas.translate(left.toFloat(), 40f)
            canvas.clipPath(Path().apply { addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW) })
            canvas.translate(-size * 0.25f, -size * 0.25f)
            draw(size * 3 / 2)
            canvas.restore()
        }
        fun colour(edge: Int) = listOf(icon.background, icon.foreground).forEach { it.setBounds(0, 0, edge, edge); it.draw(canvas) }
        masked(40, 400, ::colour)
        masked(480, 130, ::colour)
        masked(650, 400) { edge ->
            canvas.drawColor(Color.rgb(200, 225, 205))
            icon.monochrome!!.apply { setBounds(0, 0, edge, edge); setTint(Color.rgb(20, 60, 40)); draw(canvas) }
        }
        File(out!!).mkdirs()
        File(out, "icon.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
