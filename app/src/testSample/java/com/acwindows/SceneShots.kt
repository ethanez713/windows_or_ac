package com.acwindows

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.time.Duration

/** Draws every sample scene, in each look ACW_LOOK lists, to a PNG in the folder named by ACW_SHOTS; without it, does nothing. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
internal class SceneShots(private val scene: Scene, private val look: String) {
    @Test fun draw() {
        val out = System.getenv("ACW_SHOTS")
        assumeTrue(out != null)
        val only = System.getenv("ACW_SCENES")?.split(",")
        assumeTrue(only == null || scene.name in only)
        RuntimeEnvironment.setQualifiers(
            (if ("land" in look) "w891dp-h411dp-land" else "w411dp-h891dp-port") + (if ("light" in look) "-notnight" else "-night") + "-xhdpi",
        )
        RuntimeEnvironment.setFontScale(if ("large" in look) 1.3f else 1f)
        // At the default 1 ms a frame, an endless spinner costs minutes.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(50))
        val context = RuntimeEnvironment.getApplication()
        Locations.save(context, SampleWeather.places)
        if ("12h" !in look) Clock.save(context, Clock.H24)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.Theme_App)
        controller.setup()
        activity.setThemedContent { scene.content {} }
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        val views = windowRoots()
        val base = activity.window.decorView
        val bmp = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        views.forEachIndexed { i, v ->
            canvas.save()
            if (i > 0) {
                canvas.drawColor(0x99000000.toInt())
                canvas.translate((base.width - v.width) / 2f, (base.height - v.height) / 2f)
            }
            v.draw(canvas)
            canvas.restore()
        }
        File(out!!).mkdirs()
        File(out, "$look-${scene.name}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun windowRoots(): List<View> {
        val type = Class.forName("android.view.WindowManagerGlobal")
        val global = type.getMethod("getInstance").invoke(null)
        return type.getDeclaredField("mViews").apply { isAccessible = true }.get(global) as List<View>
    }

    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun scenes() = (System.getenv("ACW_LOOK") ?: "dark").split(",").flatMap { look -> Scene.entries.map { arrayOf<Any>(it, look) } }
    }
}
