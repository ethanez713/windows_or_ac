package com.acwindows

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/** Whether a surface is drawn light, dark, or as the phone is set. */
enum class ThemeChoice(val label: String) {
    AUTO("Auto"), LIGHT("Light"), DARK("Dark");

    fun isDark(context: Context): Boolean = when (this) {
        AUTO -> Tokens.isDarkTheme(context)
        LIGHT -> false
        DARK -> true
    }
}

private val LocalPalette = staticCompositionLocalOf { Tokens.of(dark = true) }

/** `Skin.palette`: the colour set in force. Wrap a value with `Color(...)` at the call site. */
object Skin {
    val palette: Palette
        @Composable @ReadOnlyComposable get() = LocalPalette.current
}

private fun schemeOf(p: Palette) = (if (p.dark) darkColorScheme() else lightColorScheme()).copy(
    primary = Color(p.accent),
    onPrimary = Color(p.onAccent),
    background = Color(p.bg),
    onBackground = Color(p.ink),
    surface = Color(p.panel),
    onSurface = Color(p.ink),
    surfaceVariant = Color(p.alt),
    onSurfaceVariant = Color(p.muted),
    outlineVariant = Color(p.line),
    error = Color(p.red),
)

/** Line heights as written: the platform's extra leading would make every row a few dp taller. */
private val baseText = TextStyle(
    fontFamily = Ui,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/**
 * [textScale] is the app's text-size setting. It multiplies the system font scale rather than
 * replacing it, and touches only `sp`.
 */
@Composable
fun AcWindowsTheme(
    textScale: Float = 1f,
    theme: ThemeChoice = ThemeChoice.AUTO,
    content: @Composable () -> Unit,
) {
    val d = LocalDensity.current
    val dark = when (theme) {
        ThemeChoice.AUTO -> isSystemInDarkTheme()
        ThemeChoice.LIGHT -> false
        ThemeChoice.DARK -> true
    }
    val palette = Tokens.of(dark)
    (LocalView.current.context as? Activity)?.let { MatchSystemBars(it, palette) }
    CompositionLocalProvider(
        LocalDensity provides Density(density = d.density, fontScale = d.fontScale * textScale),
        LocalPalette provides palette,
    ) {
        MaterialTheme(colorScheme = schemeOf(palette)) {
            CompositionLocalProvider(LocalTextStyle provides baseText, content = content)
        }
    }
}

@Composable
private fun MatchSystemBars(activity: Activity, palette: Palette) = SideEffect {
    activity.window.decorView.setBackgroundColor(palette.bg)
    WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
        isAppearanceLightStatusBars = !palette.dark
        isAppearanceLightNavigationBars = !palette.dark
    }
}

/**
 * Shows [content] in the app's own theme and text size. Both are re-read whenever the screen
 * comes back, because Settings may have changed them.
 */
fun ComponentActivity.setThemedContent(content: @Composable () -> Unit) = setEdgeToEdgeContent {
    var cfg by remember { mutableStateOf(AppConfig.load(this)) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { cfg = AppConfig.load(this) }
    AcWindowsTheme(cfg.appTextScalePct / 100f, cfg.theme, content)
}

/** For a screen that brings its own [AcWindowsTheme]. */
fun ComponentActivity.setEdgeToEdgeContent(content: @Composable () -> Unit) {
    enableEdgeToEdge()
    if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
    setContent(content = content)
}

/** The temperature line, and a score bar held down by heat, once a reading passes the hot mark. */
val HotRedArgb = 0xFFF2484B.toInt()

/** [highColor] at/above [highF], [lowColor] at/below [lowF], else [base]. */
fun segmentTintArgb(
    midF: Double, base: Int, highF: Double, lowF: Double, highColor: Int, lowColor: Int,
): Int = when {
    midF >= highF -> highColor
    midF <= lowF -> lowColor
    else -> base
}

/** The temperature line's colour for one reading. */
fun tempLineArgb(tempF: Double, c: Comfort, baseArgb: Int, coldArgb: Int): Int =
    segmentTintArgb(tempF, baseArgb, c.tempLineHotF, c.tempLineColdF, HotRedArgb, coldArgb)
