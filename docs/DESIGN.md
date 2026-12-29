# Design rules

What the app and the widget draw, and the rules that are easy to break by accident. The
values live in code: colours in `DesignTokens.kt`, type in `Type.kt`, controls in `Parts.kt`,
the graph in `GraphPainter.kt` and `DayGraph.kt`.

## What it is for

A dense utility. The data tells the story: no headline sentence, no illustration, no
decorative space. A label is a noun or a number, a button is a verb. When looks and density
disagree, density wins, down to the floors: 40 dp for anything tapped, 4.5:1 for text.

## Layout

- **Days sit in calendar weeks**, each its own card. The week starts on the phone's own first
  day.
- **The open day has its own ground**, header and graph together, with a rule above and below, so
  it cannot be read as one more row.
- **The graph runs edge to edge in its card.** Nothing is reserved for a scale or a legend:
  each scale label sits on the plot beside its gridline, on whichever side the curves leave
  clear, and each high, low and peak is written at its point.
- **A label never crosses a curve or another label.** `PlotLabels.kt` places them and
  `PlotLabelsTest` holds it to that. A label with no clear spot is left out; its number is
  still in the readout.
- **The hour under the finger is also labelled on the graph**: temperature, dew point and rain,
  beside its line. Other labels give way to these.
- **One readout line follows the finger.** It names every value of the hour touched, so
  nothing on the plot needs a tooltip.
- The app and the widget share one painter. A small widget keeps only the 60° and 80° lines.

## Colour

- **Data colours are not theme colours.** Each series hue has a meaning the reader has
  learned (this one is dew point, that one is rain). Light and dark change only its shade;
  never replace one with an accent.
- **A hue has two values: the mark and the ink.** `hot` draws the line, `hotInk` writes the
  number. In light mode the mark's shade is too pale to read as text. Marks clear 3:1 on the
  card and inks clear 4.5:1 on every ground they are written on; `TokensTest` enforces both.
- **Colours are vivid and far apart; greys are neutral to slightly warm, never blue.**
  `TokensTest` holds the greys to that.
- **`faint` is for icons and rules, never for text.**
- **Every state is also said in words.** A coloured dot or strip always has its number, its
  name or its reason beside it, and a spoken description.

## Type

Sans everywhere: Barlow for titles, labels and controls, Barlow Semi Condensed for numbers and
anything in a table or on a graph. The one serif is Piazzolla, for the name of the place at the
top of the home screen.

## Encodings

- **A condition is a colour and a texture together** (`Condition.kt`, `Textures.kt`): chevrons
  for heat, frost glints for cold, waves for humid air, drops for rain, bolts for storms, specks
  for smoke. The same pair marks score bars, rain columns
  and the widget's WIN bar, so what a day is like can be read without its numbers. An open hour is plain.
- Frost glints are too small to read as shapes: they should register as ice, not as symbols.
- A closed hour's bar keeps a short stub at any score, so its reason shows at 0. A bar at 0 is
  also greyed, which is what tells it from a small score.
- Temperature and dew point share one axis because they share a unit. Neither needs a label:
  dew point is always the lower.
- **A line shows its state only in its own colour and stroke**, never with marks set on it or a
  change of thickness. The temperature is always solid: amber, white past its cold mark and red
  past its hot one, turning quickly so no hour is a mix. Where the ground is too pale for white,
  a dark edge rings it. Only the dew point breaks: solid inside its full-score band, dots outside.
- Rain is columns: **height is the chance, width is the intensity**. At the plot edge, clamp
  a column's centre and never its width.
- Air quality, UV and cloud are thin round-ended bars, since one running value has no shape to
  plot. Colour runs smoothly between hours. The app writes the numbers on them; the widget's
  are too thin for that and are tagged in the gutter.
- **Cloud cover is a screen of white dots on the sky's colour, never a gradient.** The dots'
  area equals the cover, so half cloud looks half covered (`CloudRamp.kt`).
- "Now" is drawn at the real clock time, so the gap to the edge of the widget's graph shows
  how old its data is.
- Weather glyphs come from the hour's own rain and thunder chances (`wxRank`), so an icon
  cannot contradict the percentage beside it.

## Traps

- **To find what is wrong with a day, rank by `severity`, not by score.** The score is a
  product that reaches 0 as soon as one factor does, so every closed hour ties and the
  "worst" one is whichever came first.
- **Hours are points, not slots.** The first and last sit on the plot edges, so anything
  centred there loses half its width unless it is clamped.
- **Measure a label before placing it.** Whether two of them collide depends on the time of
  day, the unit and the text size.

## Looking at it

The `sample` build type installs beside the real app with invented weather and a scene for
every state, including the ones that need something to go wrong:

```bash
./gradlew assembleSample
adb shell am start -n com.acwindows.sample/com.acwindows.SampleActivity -e scene OFFLINE
```

Add `--ez pin true` to have the launcher offer the widget.

`SceneShots` draws the same scenes to PNGs without a device, `WidgetShots` the widget and
`IconShots` the launcher icon:

```bash
ACW_SHOTS=/tmp/shots ACW_LOOK=dark,light-large ./gradlew testSampleUnitTest --tests '*Shots*'
```
