package com.acwindows

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SourcesSheet(
    state: AppState, cfg: AppConfig, unit: TempUnit, updatedAtMs: Long, onKeys: () -> Unit, onRefresh: () -> Unit, onDismiss: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val p = Skin.palette
    ModalBottomSheet(
        onDismiss, sheetState = sheet, containerColor = Color(p.panel), contentColor = Color(p.ink), tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        dragHandle = {
            Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(Color(p.faint)))
            }
        },
    ) {
        SourcesContent(
            state, cfg, unit, updatedAtMs, onKeys, onRefresh,
            onClose = { scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() } },
        )
    }
}

@Composable
internal fun SourcesContent(
    state: AppState, cfg: AppConfig, unit: TempUnit, updatedAtMs: Long, onKeys: () -> Unit, onRefresh: () -> Unit, onClose: () -> Unit,
) {
    val p = Skin.palette
    val context = LocalContext.current
    val c = state.consensus
    fun time(ms: Long?) = ms?.let { cfg.clock.compact(minutesOf(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime().toString())) }
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Title("Sources", Modifier.weight(1f))
            IconAction(R.drawable.ic_close, "Close", onClick = onClose)
        }
        SourceTableRow("", listOf("temp", "dew", "RH", "mph", "AQI", "weight", "read"), Color(p.muted), header = true)
        SourceTableRow(
            "Weighted median",
            listOf(
                c.tempF?.let(unit::tenth), c.dewPointF?.let(unit::tenth), c.humidityPct?.round(), c.windMph?.round(), c.aqi?.toString(), "",
                time(updatedAtMs.takeIf { it > 0 }),
            ),
            Color(p.accentInk), Modifier.background(Color(p.accentBg)),
        )
        val order = AppConfig.KNOWN_SOURCES
        state.sources.sortedBy { order.indexOf(it.source).let { i -> if (i < 0) order.size else i } }.forEach { r ->
            val info = sourceInfo(r.source)
            val open = info.url?.let { url ->
                Modifier.clickable(onClickLabel = "Open its website") {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                }
            } ?: Modifier
            if (r.ok) {
                SourceTableRow(
                    info.name,
                    listOf(
                        r.tempF?.let(unit::tenth), r.dewPointF?.let(unit::tenth), r.humidityPct?.round(), r.windMph?.round(), r.aqi?.toString(),
                        cfg.sourceWeights[r.source]?.let(::plain), time(r.readAtMs),
                    ),
                    Color(p.ink), open, link = info.url != null,
                )
            } else {
                val (trouble, words) = troubleOf(r)
                SourceProblemRow(info.name, words, Color(if (trouble == Trouble.NOT_COVERED) p.muted else p.red), open, link = info.url != null)
            }
        }
        val answered = state.sources.map { it.source }
        SecretsStore.Key.entries.filterNot { cfg.secrets.has(it) || it.id in answered }.forEach { key ->
            SourceProblemRow(sourceInfo(key.id).name, "add free key", Color(p.accentInk), Modifier.clickable(onClick = onKeys), link = false)
        }
        Row(Modifier.topRule().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Weights and keys", Modifier.weight(1f), 42.dp, onClick = onKeys)
            PrimaryButton("Refresh", Modifier.weight(1f), 42.dp, R.drawable.ic_refresh, onClick = onRefresh)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Title("Temperature spread", size = 16.sp)
            Caption(agreementText(c, unit))
        }
        TemperatureSpread(state.sources, c, cfg, unit)
    }
}

private fun Double.round() = roundToInt().toString()



private val COLUMNS = listOf(38f, 38f, 27f, 29f, 31f, 41f, 39f)

/** Whether a row laid out for one line of names and numbers has run out of width for both. */
@Composable
internal fun largeType() = LocalDensity.current.fontScale > 1.12f

/** At large type the name moves to its own line, so the seven columns keep theirs. */
@Composable
private fun SourceTableRow(
    name: String, values: List<String?>, ink: Color, modifier: Modifier = Modifier, header: Boolean = false, link: Boolean = false,
) {
    val stacked = largeType()
    val faint = Color(Skin.palette.muted)
    Column(
        Modifier.topRule().then(modifier).fillMaxWidth().heightIn(min = if (header) 26.dp else 40.dp)
            .padding(horizontal = 14.dp, vertical = if (stacked && !header) 4.dp else 0.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        if (stacked && !header) SourceName(name, ink, link)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
            if (!stacked) Box(Modifier.weight(1f)) { SourceName(name, ink, link) }
            values.forEachIndexed { i, v ->
                Data(
                    v ?: "–", Modifier.width(textDp(COLUMNS[i])), if (v == null) faint else ink,
                    if (header) FontWeight.Normal else FontWeight.Medium, if (header) 12.5.sp else 14.sp, TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun SourceName(name: String, ink: Color, link: Boolean) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Data(name, Modifier.weight(1f, fill = false), ink)
        if (link) Glyph(R.drawable.ic_external, null, 11.dp, Color(Skin.palette.faint))
    }

@Composable
private fun SourceProblemRow(name: String, words: String, ink: Color, modifier: Modifier, link: Boolean) = Row(
    Modifier.topRule().then(modifier).fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 14.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    SourceName(name, Color(Skin.palette.ink), link)
    Data(words, Modifier.weight(1f), ink, FontWeight.Medium, align = TextAlign.End, maxLines = 2)
}

/** Every source's temperature on one line, a heavier weight as a bigger dot, with the median marked. */
@Composable
private fun TemperatureSpread(sources: List<SourceReading>, c: Consensus, cfg: AppConfig, unit: TempUnit) {
    val readings = sources.filter { it.ok && it.tempF != null }
    if (readings.isEmpty()) {
        Caption("no temperatures", Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
        return
    }
    val context = LocalContext.current
    val density = LocalDensity.current
    val palette = Skin.palette
    val g = remember(palette, density) { GraphPainter(palette, GraphType(context), density.density, density.density * density.fontScale) }
    val spoken = readings.joinToString { "${sourceInfo(it.source).name} ${unit.tenth(it.tempF!!)}" }
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        Canvas(Modifier.fillMaxWidth().height(textDp(78f)).semantics { contentDescription = "Temperature spread: $spoken" }) {
            val values = readings.map { unit.fromF(it.tempF!!) }
            val low = floor(values.min() - 0.5)
            val high = ceil(values.max() + 0.5)
            val inset = 20.dp.toPx()
            fun x(v: Double) = (inset + (v - low) / (high - low) * (size.width - 2 * inset)).toFloat()
            val lineY = size.height * 0.6f
            drawIntoCanvas { canvas ->
                val out = canvas.nativeCanvas
                g.bar(out, 0f, lineY - g.dp, size.width, lineY + g.dp, palette.line)
                val step = generateSequence(1) { if (it == 1) 2 else if (it == 2) 5 else it * 2 }.first { (x(low + it) - x(low)) >= 34 * g.sp }
                generateSequence(ceil(low / step).toInt() * step) { it + step }.takeWhile { it <= high }.forEach { v ->
                    g.upright(out, x(v.toDouble()), lineY - 4 * g.dp, lineY + 4 * g.dp, palette.faint, 1f)
                    val text = "$v°"
                    g.text(out, text, x(v.toDouble()) - g.width(text, 12f, g.type.medium) / 2, size.height - 6 * g.dp, 12f, g.type.medium, palette.muted)
                }
                c.tempF?.let { g.upright(out, x(unit.fromF(it)), lineY - 11 * g.dp, lineY + 11 * g.dp, palette.accent, 2.5f) }
                val spots = PlotLabels(size.width, lineY - 8 * g.dp, 2 * g.dp)
                readings.forEachIndexed { i, r ->
                    val weight = cfg.sourceWeights[r.source] ?: 1.0
                    val radius = if (weight <= 0) 3f else if (weight > 1) 7f else 5f
                    g.dot(out, x(values[i]), lineY, radius, Tokens.withAlpha(palette.temp, if (weight <= 0) 0.4f else 0.85f))
                }
                readings.indices.sortedBy { values[it] }.forEach { i ->
                    val name = sourceInfo(readings[i].source).short
                    val at = Pt(x(values[i]), lineY - 16 * g.dp)
                    spots.claim(spots.around(at, g.width(name, 12f, g.type.medium), g.capHeight(12f), above = true))
                        ?.let { g.text(out, name, it.left, it.bottom, 12f, g.type.medium, palette.ink) }
                }
            }
        }
    }
}
