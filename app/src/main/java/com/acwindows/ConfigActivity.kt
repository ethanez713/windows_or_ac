package com.acwindows

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.ViewModel

/**
 * The app's settings, shared by every widget. There is no Save button: edits are staged and
 * committed on leaving, and "Discard changes" backs out of them. A key has its own Save,
 * because half a pasted key is never worth keeping.
 */
class ConfigActivity : ComponentActivity() {

    /** Outlives a rotation, which must neither save nor lose what is staged. */
    internal class Staged : ViewModel() {
        var saved by mutableStateOf<SettingsDraft?>(null)
        var draft by mutableStateOf<SettingsDraft?>(null)
    }

    private val staged: Staged by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (staged.saved == null) SettingsDraft.load(this).let { staged.saved = it; staged.draft = it }
        setEdgeToEdgeContent {
            val draft = staged.draft ?: return@setEdgeToEdgeContent
            AcWindowsTheme(draft.textScale / 100f, draft.theme) {
                SettingsScreen(
                    draft, changed = draft != staged.saved, atSources = intent.getBooleanExtra(AT_SOURCES, false),
                    onChange = { staged.draft = it }, onDiscard = { staged.draft = staged.saved }, onBack = ::finish,
                )
            }
        }
    }

    /** Back: commit before the screen behind resumes, so it sees the new settings. */
    override fun onPause() {
        super.onPause()
        if (isFinishing) commit()
    }

    /** Home or the app switcher. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) commit()
    }

    private fun commit() {
        val draft = staged.draft ?: return
        if (draft == staged.saved) return
        draft.save(this, AppConfig.load(this).comfort)
        SettingsDraft.load(this).let { staged.saved = it; staged.draft = it }
        refetch(this)
    }

    companion object {
        /** Opens the screen at the source list. */
        const val AT_SOURCES = "atSources"

        /** Cached scores were made with the old settings. */
        internal fun refetch(context: Context) {
            WidgetCache.clearAll(context)
            ForecastWidgetProvider.refreshNow(context)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SettingsScreen(
    draft: SettingsDraft, changed: Boolean, atSources: Boolean, onChange: (SettingsDraft) -> Unit, onDiscard: () -> Unit, onBack: () -> Unit,
) {
    val sources = remember { BringIntoViewRequester() }
    var editing by remember { mutableStateOf<SecretsStore.Key?>(null) }
    val context = LocalContext.current
    var keys by remember { mutableStateOf(SecretsStore.load(context).keys) }
    if (atSources) LaunchedEffect(Unit) { sources.bringIntoView() }

    Column(Modifier.fillMaxSize().background(Color(Skin.palette.bg)).statusBarsPadding().imePadding()) {
        ScreenHeader("Settings", onBack) { if (changed) TextAction("Discard changes", onClick = onDiscard) }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 10.dp, end = 10.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DisplaySection(draft, onChange)
            OpenWindowsSection(draft, onChange)
            Box(Modifier.bringIntoViewRequester(sources)) { SourcesSection(draft, keys, onChange) { editing = it } }
            PlacesSection()
        }
    }
    editing?.let { key ->
        KeyDialog(key, SecretsStore.get(context, key).orEmpty(), onDismiss = { editing = null }) { value ->
            SecretsStore.save(context, mapOf(key to value))
            keys = SecretsStore.load(context).keys
            editing = null
            ConfigActivity.refetch(context)
        }
    }
}

@Composable
private fun DisplaySection(d: SettingsDraft, onChange: (SettingsDraft) -> Unit) = Section("Display") {
    SettingRow("Units", rule = false) { Segments(TempUnit.entries, d.unit, "Units", { it.suffix }) { onChange(d.withUnit(it)) } }
    SettingRow("Clock") { Segments(Clock.entries, d.clock, "Clock", { it.label }) { onChange(d.copy(clock = it)) } }
    SettingRow("Today starts at") {
        Segments(DayViewMode.entries, d.view, "Today starts at", { if (it == DayViewMode.TODAY) "Midnight" else "Now" }) { onChange(d.copy(view = it)) }
    }
    SettingRow("Text size") { ValueSlider(d.textScale, 60..200, "Text size", "${d.textScale}%", step = 5) { onChange(d.copy(textScale = it)) } }
    SettingRow("Theme") { Segments(ThemeChoice.entries, d.theme, "Theme", { it.label }) { onChange(d.copy(theme = it)) } }
}

@Composable
private fun OpenWindowsSection(d: SettingsDraft, onChange: (SettingsDraft) -> Unit) = Section("Open windows") {
    val p = Skin.palette
    SettingRow("When the score is at least", rule = false) {
        ValueSlider(d.score, 0..100, "Lowest score to open at", "${d.score}", valueWidth = 30f) { onChange(d.copy(score = it)) }
    }
    Row(Modifier.fillMaxWidth().topRule().heightIn(min = 24.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(textDp(FACTOR_W)))
        listOf("0 below", "full from", "full to", "0 above").forEach { Caption(it, Modifier.weight(1f), align = TextAlign.Center) }
    }
    fun rampBoxes(ramp: Ramp, set: (Ramp) -> SettingsDraft) = listOf(
        RampBox("0 below", ramp.zeroBelow.text) { onChange(set(ramp.copy(zeroBelow = ramp.zeroBelow.copy(text = it)))) },
        RampBox("full from", ramp.fullFrom.text) { onChange(set(ramp.copy(fullFrom = ramp.fullFrom.copy(text = it)))) },
        RampBox("full to", ramp.fullTo.text) { onChange(set(ramp.copy(fullTo = ramp.fullTo.copy(text = it)))) },
        RampBox("0 above", ramp.zeroAbove.text) { onChange(set(ramp.copy(zeroAbove = ramp.zeroAbove.copy(text = it)))) },
    )
    FactorRow("Temp ${d.unit.suffix}", Color(p.hotInk), Color(p.hot), rampBoxes(d.temp) { d.copy(temp = it) })
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val coldName = if (p.dark) "Line white below" else "Line black below"
        Caption(coldName, Modifier.weight(1f), maxLines = 2)
        NumberBox(d.lineCold.text, { onChange(d.copy(lineCold = d.lineCold.copy(text = it))) }, coldName, Modifier.width(textDp(52f)))
        Caption("Line red above", Modifier.weight(1f), align = TextAlign.End, maxLines = 2)
        NumberBox(d.lineHot.text, { onChange(d.copy(lineHot = d.lineHot.copy(text = it))) }, "Line red above", Modifier.width(textDp(52f)))
    }
    FactorRow("Dew ${d.unit.suffix}", Color(p.dewInk), Color(p.dew), rampBoxes(d.dew) { d.copy(dew = it) })
    FactorRow(
        "AQI", Color(p.aqiInk), Color(p.aqi),
        listOf(
            null, null, RampBox("full to", d.aqiFull) { onChange(d.copy(aqiFull = it)) }, RampBox("0 above", d.aqiZero) { onChange(d.copy(aqiZero = it)) },
        ),
    )
    FactorRow(
        "Rain %", Color(p.rainInk), Color(p.rain),
        listOf(
            null, null, RampBox("full to", d.rainFull) { onChange(d.copy(rainFull = it)) }, RampBox("0 above", d.rainZero) { onChange(d.copy(rainZero = it)) },
        ),
    )
}

private class RampBox(val name: String, val text: String, val onType: (String) -> Unit)

private const val FACTOR_W = 62f

/** A factor's corners over the shape they make: the score is full where the band is, and gone past its ends. */
@Composable
private fun FactorRow(name: String, ink: Color, fill: Color, boxes: List<RampBox?>) {
    val values = boxes.map { it?.text?.number() }
    val given = values.filterNotNull()
    val ordered = given.zipWithNext().all { (a, b) -> a <= b }
    val track = Color(Skin.palette.alt)
    Column(Modifier.topRule().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Body(name, Modifier.width(textDp(FACTOR_W) - 6.dp), ink, FontWeight.SemiBold, maxLines = 1)
            boxes.forEach { box ->
                if (box == null) Box(Modifier.weight(1f))
                else NumberBox(box.text, box.onType, "$name, ${box.name}", Modifier.weight(1f), signed = boxes[0] != null)
            }
        }
        Row {
            Box(Modifier.width(textDp(FACTOR_W)))
            Box(
                Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(2.dp)).drawBehind {
                    drawRect(track)
                    if (!ordered || given.size < 2) return@drawBehind
                    val low = values[0]?.let { it - (given.last() - it) * 0.12 } ?: 0.0
                    val high = given.last() + (given.last() - low) * 0.12
                    if (high <= low) return@drawBehind
                    fun x(v: Double) = ((v - low) / (high - low) * size.width).toFloat()
                    val left = values[0]?.let { listOf(x(it), x(values[1] ?: it)) } ?: listOf(0f, 0f)
                    drawPath(
                        Path().apply {
                            moveTo(left[0], size.height)
                            lineTo(left[1], 0f)
                            lineTo(x(given[given.size - 2]), 0f)
                            lineTo(x(given.last()), size.height)
                            close()
                        },
                        fill,
                    )
                },
            )
        }
        if (!ordered) Caption("each number has to be at least the one before it", color = Color(Skin.palette.red), maxLines = 2)
    }
}

@Composable
private fun SourcesSection(d: SettingsDraft, keys: Set<String>, onChange: (SettingsDraft) -> Unit, onKey: (SecretsStore.Key) -> Unit) =
    Section("Sources", "now = weighted median, 0 = ignored") {
        Row(Modifier.fillMaxWidth().heightIn(min = 24.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f))
            if (!largeType()) Caption("key", Modifier.width(textDp(KEY_W)))
            Caption("weight", Modifier.width(textDp(WEIGHT_W)), align = TextAlign.Center)
        }
        AppConfig.KNOWN_SOURCES.forEach { source ->
            val info = sourceInfo(source)
            val key = keyFor(source)
            Row(
                Modifier.fillMaxWidth().topRule().heightIn(min = 44.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (largeType()) {
                    Column(Modifier.weight(1f)) {
                        Body(info.name, weight = FontWeight.Medium, maxLines = 1)
                        KeyState(key, source in keys, Modifier, onKey)
                    }
                } else {
                    Body(info.name, Modifier.weight(1f), weight = FontWeight.Medium, maxLines = 1)
                    KeyState(key, source in keys, Modifier.width(textDp(KEY_W)), onKey)
                }
                WeightStepper(info.name, d.weights.getValue(source)) { onChange(d.copy(weights = d.weights + (source to it))) }
            }
        }
    }

@Composable
private fun KeyState(key: SecretsStore.Key?, saved: Boolean, modifier: Modifier, onKey: (SecretsStore.Key) -> Unit) {
    val p = Skin.palette
    Row(
        modifier.then(if (key == null) Modifier else Modifier.heightIn(min = 40.dp).clickable(role = Role.Button) { onKey(key) }),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (key != null) Glyph(if (saved) R.drawable.ic_key else R.drawable.ic_plus, null, 13.dp, Color(p.accent))
        Caption(
            if (key == null) "none needed" else if (saved) "saved, change" else "add free key",
            color = Color(if (key == null) p.muted else p.accentInk),
        )
    }
}

private const val KEY_W = 92f
private const val WEIGHT_W = 122f

/** Whole steps from the buttons; the number itself takes any decimal from 0 to 10. */
@Composable
private fun WeightStepper(name: String, text: String, onChange: (String) -> Unit) {
    fun step(by: Int) = onChange(plain(((text.number() ?: 1.0) + by).coerceIn(0.0, 10.0)))
    val p = Skin.palette
    Row(
        Modifier.width(textDp(WEIGHT_W)).clip(ControlShape).background(Color(p.alt)), verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(R.drawable.ic_minus, "Less weight for $name") { step(-1) }
        NumberBox(text, onChange, "Weight of $name", Modifier.weight(1f), signed = false)
        IconAction(R.drawable.ic_plus, "More weight for $name") { step(1) }
    }
}

@Composable
private fun PlacesSection() = Section("Places and widgets") {
    val context = LocalContext.current
    val places = Locations.load(context)
    val names = places.take(3).joinToString { it.label } + if (places.size > 3) " +${places.size - 3}" else ""
    LinkRow("Locations", names, rule = false) { context.startActivity(Intent(context, LocationsActivity::class.java)) }
    val widgets = ForecastWidgetProvider.widgetIds(context)
    if (widgets.isEmpty()) SettingRow("Widget") { Caption("none on the home screen") }
    widgets.forEach { id ->
        val widget = ForecastWidgetConfig.load(context, id)
        LinkRow("Widget, ${ForecastWidgetProvider.locationOf(context, id).label}", "${widget.hours} h, ${widget.theme.label.lowercase()}") {
            context.startActivity(
                Intent(context, ForecastWidgetSettingsActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
            )
        }
    }
}

@Composable
private fun LinkRow(label: String, detail: String, rule: Boolean = true, onClick: () -> Unit) =
    SettingRow(label, Modifier.clickable(role = Role.Button, onClick = onClick), rule) {
        Caption(detail, Modifier.widthIn(max = 200.dp), align = TextAlign.End)
        Glyph(R.drawable.ic_open, null, 15.dp, Color(Skin.palette.faint))
    }

/** The frame every dialog shares. */
@Composable
internal fun CardDialog(title: String, onDismiss: () -> Unit, corner: @Composable () -> Unit = {}, content: @Composable () -> Unit) =
    Dialog(onDismiss) {
        Card {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Title(title, Modifier.weight(1f), size = 17.sp)
                    corner()
                }
                content()
            }
        }
    }

@Composable
internal fun KeyDialog(key: SecretsStore.Key, saved: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val context = LocalContext.current
    // Plain remember on purpose: saved instance state would write a typed key to disk elsewhere.
    var text by remember { mutableStateOf(saved) }
    var shown by remember { mutableStateOf(false) }
    CardDialog("${sourceInfo(key.id).name} key", onDismiss, corner = {
        TextAction("Get a free key") { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(key.signupUrl))) } }
    }) {
        Field(
            text, { text = it }, "Key", Modifier.fillMaxWidth(), hint = "paste the key",
            keyboard = KeyboardOptions(autoCorrect = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            actions = KeyboardActions(onDone = { onSave(text) }),
            transform = if (shown) VisualTransformation.None else PasswordVisualTransformation(), focusFirst = true,
        ) {
            IconAction(if (shown) R.drawable.ic_hide else R.drawable.ic_show, if (shown) "Hide the key" else "Show the key") { shown = !shown }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (saved.isNotEmpty()) SecondaryButton("Remove", height = 36.dp, ink = Color(Skin.palette.red)) { onSave("") }
            Spring()
            SecondaryButton("Cancel", height = 36.dp, onClick = onDismiss)
            PrimaryButton("Save", height = 36.dp, enabled = text.trim() != saved) { onSave(text) }
        }
    }
}
