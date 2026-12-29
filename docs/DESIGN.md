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
- **The graph runs edge to edge in its card.** Nothing is reserved for a scale or a legend:
  each scale label sits on the plot beside its gridline, on whichever side the curves leave
  clear, and each high, low and peak is written at its point.
- **A label never crosses a curve or another label.** `PlotLabels.kt` places them and
  `PlotLabelsTest` holds it to that. A label with no clear spot is left out; its number is
  still in the readout.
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
- **`faint` is for icons and rules, never for text.**
- **Every state is also said in words.** A coloured dot or strip always has its number, its
  name or its reason beside it, and a spoken description.

## Type

Piazzolla SemiBold for screen, sheet and section titles and for notices. Barlow for labels
and controls, Barlow Semi Condensed for numbers and anything in a table or on a graph.

## Encodings

- Temperature and dew point share one axis because they share a unit. Neither needs a label:
  dew point is always the lower. Outside its comfort band a line is thicker.
- Rain is columns: **height is the chance, width is the intensity**. At the plot edge, clamp
  a column's centre and never its width.
- Score, air quality, UV and cloud are strips of hours, since one running value has no shape
  to plot. The widget draws each as one gradient, tagged in the gutter beside it, because its
  bars are too thin to hold a number.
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

`SceneShots` draws the same scenes to PNGs without a device:

```bash
ACW_SHOTS=/tmp/shots ACW_LOOK=light-large ./gradlew testSampleUnitTest --tests '*SceneShots*'
```
