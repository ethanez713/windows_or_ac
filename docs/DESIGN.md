# Design rules

What the app and the widget draw, and the rules that are easy to break by accident. The
values live in code: colours in `DesignTokens.kt`, ramps in `AqiRamp.kt`, `UvRamp.kt` and
`CloudRamp.kt`, type in `Type.kt`.

## Colour

- **Data colours are not theme colours.** Each series hue has a meaning the reader has
  learned (this one is dew point, that one is rain). Light and dark change only its
  lightness; never replace one with an accent.
- **Every mark clears 3:1 against its card**, in both themes. `TokensTest` enforces it. This
  is why the light theme darkens the published EPA green and yellow, which measure about
  1.05:1 on off-white.
- **A closed hour says why.** Its score bar is a neutral grey mixed with a little of the
  limiting factor's hue. Cold is the exception: a full-strength ice blue with snowflakes,
  because at a 38% mix it reads as dew or rain.
- **The day/night tint flips with the theme.** It darkens paper and lightens dark ground, so
  it goes on the night half in light mode and the day half in dark mode.

## Type

Piazzolla for headings only, Instrument Sans for labels at 12sp and up, IBM Plex Mono for
every number, time and axis label. Only the mono goes below 12sp.

## Encodings

- Temperature is a solid line and dew point a dashed one, on one axis because they share a
  unit. Neither needs a label: dew point is always the lower.
- Rain is columns: **height is the chance, width is the intensity**. At the plot edge, clamp
  a column's centre and never its width.
- Air quality, UV and cloud are strips, since one running value has no shape to plot.
- "Now" is drawn at the real clock time, so the gap to the edge of the widget's chart shows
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
