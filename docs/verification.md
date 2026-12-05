# Verifying a wave

A wave is done when all four levels pass. Run them with the emulator (or a phone) connected.

| Level | What it proves | Command |
|---|---|---|
| 1. Parity on the JVM | Each engine matches the site's own code on its fixtures | `./gradlew jvmTest` |
| 2. Parity on Android | The same fixtures pass on ART, Android's ICU regex engine and Android's number formatting | `./gradlew :parity:android:connectedDebugAndroidTest` |
| 3. Every tool on the device | Each live tool opens with fitting sample input, runs (pressing its main button if it has one) and shows a result or a friendly error; broken input gives a message; 0.5–2 MB inputs finish | `AllToolsTest` (below) |
| 4. Entry points | Text-selection Replace returns its result, a pinned shortcut is added, the widget is placed and set up, a file opens through the system picker | `EntryPointsTest` (below) |

Levels 3 and 4 save screenshots and a report on the device. Run them with `adb` so Gradle doesn't
uninstall the app (and its results) afterwards:

```bash
./gradlew :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest
```

```bash
adb install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk && adb install -r androidApp/build/outputs/apk/androidTest/debug/androidApp-debug-androidTest.apk
```

```bash
adb shell am instrument -w app.pocketkit.test/androidx.test.runner.AndroidJUnitRunner
```

```bash
adb pull /sdcard/Android/data/app.pocketkit/files/ ./device-results
```

`tool-sweep/` holds a screenshot per tool and `report.tsv` (done, or failed with the message);
`tool-limits/` the broken-input and big-input runs with timings; `entry-points/` the system flows.
Look through the tool screenshots too: a tool can "succeed" and still look wrong.

Also check by hand once per wave: rotation with a tool open (the tool moves into the side pane and
back, keeping its text), and the app being killed in the background (`adb shell am kill app.pocketkit`
after pressing Home): it reopens on the same tool with the text restored.

## What these checks found in wave 1

- Android's `Double.toString` isn't always the shortest form, so some numbers printed in long form
  (`9.999999999999999e+22` for `1e+23`). Fixed in `JsNumbers`.
- On Android, regex `\w` and `\d` match Unicode letters and digits; JavaScript's don't. CSV's regex
  find & replace now spells them out as ASCII.
- A 1.5 MB JSON file froze the screen: the code view drew one row per line, and huge inputs sat in an
  editable box. Code now draws as one block; inputs over 150,000 characters show a read-only preview.
- Live tools could run several recalculations at once while typing; runs now take turns, newest wins,
  with an "Updating…" bar after 400 ms.
- Rotating a phone to landscape (which uses the two-pane layout) lost the open tool, and a killed app
  lost typed text. Both now keep your place and your work.

## Known limits

- The Markdown engine slows down faster than the document grows on Android (its lexer slices the
  rest of the document after every token, and Android copies the string for each regex call):
  30 KB takes about 1 s, 120 KB about 4 s, 490 KB about 50 s on the emulator. The desktop JVM stays
  near 1 s. Fix: make the lexer read by position instead of slicing.
- Word counts for Chinese, Japanese and Thai are approximate (the site uses ICU dictionaries).
- The long-job service and file-tool screens are built but only exercised from wave 2 on.
