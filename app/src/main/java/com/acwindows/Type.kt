package com.acwindows

import android.content.Context
import android.graphics.Typeface
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat

/** The name of the place at the top of the home screen, and nothing else. */
val PlaceName = FontFamily(Font(R.font.piazzolla_semibold, FontWeight.SemiBold))

/** Titles, labels, buttons and settings. */
val Ui = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold),
)

/** Data: rows, readouts, captions, tables and everything written on a graph. */
val Condensed = FontFamily(
    Font(R.font.barlow_semi_condensed_regular, FontWeight.Normal),
    Font(R.font.barlow_semi_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_semi_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_semi_condensed_bold, FontWeight.Bold),
)

/** [Condensed] for the graphs, which draw with Paint so the app and the widget share them. */
class GraphType(ctx: Context) {
    val medium: Typeface = load(ctx, R.font.barlow_semi_condensed_medium)
    val semibold: Typeface = load(ctx, R.font.barlow_semi_condensed_semibold)
    val bold: Typeface = load(ctx, R.font.barlow_semi_condensed_bold)

    private fun load(ctx: Context, res: Int) = ResourcesCompat.getFont(ctx, res) ?: Typeface.DEFAULT
}
