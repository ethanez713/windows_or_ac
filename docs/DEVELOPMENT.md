# Development

Building, installing and debugging the app from the command line. What the app does is in the
[README](../README.md); how the score is reasoned is in [METHODOLOGY.md](METHODOLOGY.md), and the rules behind the
charts are in [DESIGN.md](DESIGN.md).

## What you need (all free)

- A **JDK 17**, the **Android SDK** (compileSdk 34), and **Gradle 8.7** — or
  **Android Studio**, which bundles all three:
  <https://developer.android.com/studio>. Building entirely from the command
  line works too; see [Local build & emulator](#local-build--emulator-no-android-studio).
- Your phone, with **USB debugging** on: Settings → About phone → tap *Build
  number* 7× to unlock Developer options → Developer options → enable **USB
  debugging**. (Only needed for the `adb install` path; you can also just copy
  the APK to the phone and tap it.)

## 1. Build the APK

**Android Studio (recommended):**
1. *Open* → select the repository root. Let Gradle sync finish (first sync
   downloads Gradle and the dependencies, so it needs internet). Decline any offer
   to upgrade the Android Gradle Plugin: its version is paired with the Gradle, Kotlin
   and Compose compiler versions pinned here.
2. **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
3. The APK lands at `app/build/outputs/apk/debug/app-debug.apk`.

**Command line (if you have a JDK + the Android SDK):**
```bash
./gradlew assembleDebug
# -> app/build/outputs/apk/debug/app-debug.apk
```

## 2. Put it on your phone

Either path works — both are free and local:

- **USB (adb):** `adb install -r app/build/outputs/apk/debug/app-debug.apk`
  (Android Studio's **Run ▶** also installs it.)
- **Copy + tap:** transfer `app-debug.apk` to the phone (USB, Drive, etc.), tap
  it in a file manager, and allow "install unknown apps" for that app.

## 3. Set your location

The app opens on your current location and asks for the permission. To use a place instead,
or to grant nothing, tap the place name (or gear → **Locations**) and add an address
or a latitude/longitude. Comfort thresholds are on the gear screen.

## 4. Add the widget

Long-press an empty spot on your home screen → **Widgets** → **AC / Windows**. Its settings
open first: the place, how many hours ahead, and which series to draw. Long-press the placed
widget to reopen them, or use gear → **Places and widgets**.

Tap its refresh icon to update it at once. It also refreshes itself about every 10 minutes.

## Local build & emulator (no Android Studio)

The whole loop — compile, install, run in an emulator — works from the command line. The
**toolchain is user-space** (JDK + SDK + Gradle under `$HOME`, no root); only two emulator
prerequisites on WSL2 need a one-time `sudo` (KVM access + a handful of host graphics libs).

### One-time toolchain setup (user-space, no root)

```bash
# 1. JDK 17 (Adoptium), Android cmdline-tools, Gradle 8.7 — unpacked under $HOME.
#    (`unzip` isn't needed; extract zips with: python3 -c "import zipfile,sys; zipfile.ZipFile(sys.argv[1]).extractall(sys.argv[2])" <zip> <dir>)
# 2. ~/android-tooling/env.sh exports JAVA_HOME / ANDROID_HOME / GRADLE_HOME / PATH.
source ~/android-tooling/env.sh
sdkmanager --licenses
sdkmanager "platform-tools" "platforms;android-34" "build-tools;34.0.0"   # build
sdkmanager "emulator" "system-images;android-34;google_apis;x86_64"       # emulator
```

`env.sh` is the single thing to `source` in any new shell. `local.properties` (`sdk.dir=…`)
is generated for Gradle and is gitignored.

### WSL2 emulator prerequisites (one-time, need sudo)

The emulator needs hardware acceleration and a host GL/X11 stack that a headless box lacks:

```bash
sudo chmod 666 /dev/kvm                       # grant your user KVM access (resets on WSL restart)
# …or persistently: sudo usermod -aG kvm $USER  then  wsl --shutdown (from Windows) to relog
sudo apt-get install -y libx11-xcb1 libgl1 libglx-mesa0 libegl1 libgles2 libxcb1 libxkbcommon0
```

One quirk handled automatically by the toolchain layout: the bundled qemu links
`libpulse.so.0` (audio) which isn't present; a tiny **stub** is dropped next to the qemu
binary so it loads (audio is disabled at runtime with `-no-audio`, so the stub is never
called). If you rebuild the toolchain from scratch, recreate it:
`gcc -shared -fPIC -Wl,-soname,libpulse.so.0 -o "$ANDROID_HOME/emulator/qemu/linux-x86_64/libpulse.so.0" <(echo)`.

### The `dev.sh` inner loop

```bash
./dev.sh build      # compile-verify -> app-debug.apk
./dev.sh emu        # boot the emulator HEADLESS (the reliable path on WSL2)
./dev.sh install    # build + adb install onto the running emulator/device
./dev.sh verify     # refresh the placed widget, print the fetch result from logcat
./dev.sh shot       # screenshot the emulator -> /tmp/acwindows.png
./dev.sh run        # the whole loop: emu (if needed) -> install -> verify
./dev.sh logs       # tail this app's 'AcWindows' logcat
```

`verify` broadcasts the widget's refresh action and prints what `RefreshWorker` logged. A
refresh fetches only the places that placed widgets show, so put one on the home screen
first. For example:

```
AcWindows: fetch ok=[open-meteo, nws, metno]/3 failed=[] confidence=HIGH now=74.4 hours=36
```

`./widget-check.sh` runs the instrumented test that inflates the widget the way a launcher
does, which a build alone cannot catch.

**Headless vs. windowed:** the **headless** qemu binary boots reliably with just the libs
above. The **windowed** binary (`./dev.sh emu-window`, shown via WSLg) additionally needs the
full Qt stack and is fussier — for verification you don't need the window: `./dev.sh shot`
captures the SwiftShader framebuffer (including any placed widget) as a PNG. To place the
widget itself: long-press the home screen → Widgets → drag **AC / Windows** out.

**RAM:** the box is memory-tight, so `dev.sh` caps the emulator at 1.5 GB; close other heavy
apps while it runs.

## Troubleshooting

- **The widget's now-line sits well inside the chart** — it hasn't refreshed in a
  while. Aggressive battery optimization is the usual cause (Doze also stretches the
  10-minute tick when the phone is idle). Tap its refresh icon, and exempt the
  app from battery optimization in Settings to keep it on schedule.
- **"No forecast"** — check the phone's internet. Tap the source count at the top of the
  app to see each provider's error. NWS covers only the US, so elsewhere it is listed as
  not covering the place and the others carry the forecast.
- **Address lookup finds nothing** — `Geocoder` is backed by the device's own
  geocoding service, which some de-Googled ROMs don't ship. Enter a
  latitude/longitude by hand instead; everything else works the same.

## How the code is laid out

A refresh runs through these in order:

| Step | File |
|---|---|
| Request each provider, through an on-disk cache | `WeatherSources.kt`, `ResponseCache.kt` |
| Parse each response into one row type and one unit system | `ProviderJson.kt` |
| Run them in parallel and stop waiting for stragglers | `WeatherRepository.kt` |
| Merge the current readings; merge rain and score each hour | `Consensus.kt`, `ForecastBuilder.kt`, `Score.kt` |
| Show it in the app | `AppViewModel.kt`, `ForecastScreen.kt`, `OpenDay.kt`, `DayRow.kt` |
| Draw the graph, for both | `DayGraph.kt`, `GraphPainter.kt`, `PlotLabels.kt` |
| Show it in the widget | `RefreshWorker.kt`, `WidgetCache.kt`, `ForecastPanel.kt` |

Two rules hold throughout. Temperatures are °F everywhere except at the display edge
(`Units.kt`). Forecast rows are keyed by local ISO time in the phone's zone, whichever place
is shown.

Checks, as CI runs them:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebugAndroidTest
```
