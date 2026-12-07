# Verifying a wave

A wave is done when all four levels pass. Run them with the emulator (or a phone) connected.

| Level | What it proves | Command |
|---|---|---|
| 1. Parity on the JVM | Each engine matches the site's own code on its fixtures, including a seeded corpus of 4,650 random Markdown documents (`fuzz.json`) | `./gradlew jvmTest` |
| 2. Parity on Android | The same fixtures pass on ART, Android's ICU regex engine and Android's number formatting; Chinese, Japanese, Thai, Lao, Khmer and Burmese word counts match `Intl.Segmenter` through Android's ICU (`DictionaryWordsParityTest`); Markdown stays fast (`MarkdownSpeedTest`, times in logcat under `MarkdownSpeed`) | `./gradlew :parity:android:connectedDebugAndroidTest` |
| 3. Every tool on the device | Each live tool opens with fitting sample input, runs (pressing its main button if it has one) and shows a result or a friendly error; broken input gives a message; 0.5–2 MB inputs finish; JSON Viewer shows a tree, the CSV table tools a table, CSV Charts real charts (`AllToolsTest`, `ResultViewsTest`) | below |
| 4. Entry points and files | Text-selection Replace returns its result, a pinned shortcut is added, the widget is placed and set up, a file opens through the system picker (`EntryPointsTest`); Save to Documents / Pocketkit, Save to a folder chosen in the system picker, Open, Share through FileProvider, text and files shared in, "Open with" (`FilePathsTest`); search, browse, favourites drag and launcher shortcuts, recents, text-selection menu switches, theme, clear cache, tile chooser (`ScreensTest`) | below |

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
`tool-limits/` the broken-input and big-input runs with timings; `entry-points/`, `file-paths/`,
`screens/` and `data-views/` the system flows and screens. Look through the tool screenshots too: a
tool can "succeed" and still look wrong. The browser pane can't open `file://`, so make contact
sheets (a few lines of Java with `ImageIO` do). For dark mode and tablets, run the sweep again after
`adb shell cmd uimode night yes`, and after `adb shell wm size 1800x2560 && adb shell wm density 320`
(900 dp wide: the rail and two panes); `wm size reset`, `wm density reset` and `cmd uimode night no`
put it back.

The Markdown corpus comes from the site's own marked and DOMPurify:
`node parity/harness/markdown-editor/fuzz.mjs` (and `harness.mjs` for the named samples). The JVM
test writes every difference to a file when run as `POCKETKIT_DUMP=<file> ./gradlew :engines:text:jvmTest`.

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

## What the second pass found and fixed

- **Markdown speed.** The lexer reads by position now: each rule gets a window of text it provably
  can't read past (its line, two lines for rules that look for a table head, up to the next special
  character for inline text), fenced code and HTML blocks have their start matched by the site's rule
  and their end found by scanning, and text that's built up line by line uses `StringBuilder`.
  `Regex.replace` with a lambda (which starts a new matcher, so a new copy on Android, per match) is
  replaced by one pass that marks the matches. On the emulator: 122 KB of the sample document in
  1.1 s, 488 KB in 2.9 s (was about 50 s); a 688 KB paragraph 0.6 s; 491 KB of lines full of links
  1.5 s (was 17.7 s); fenced code 0.6 s; a 15,000-row table 3.7 s; a 15,000-item list 2.8 s (was
  12.4 s); a 10,000-line list item 0.9 s (was 29 s); Windows line endings 3.4 s.
- **Markdown crash.** A block quote ending in a lazily continued list made marked report a token one
  character longer than the text left; JavaScript's `substring` clamps, Kotlin's threw
  (`StringIndexOutOfBoundsException` on 17 of the random documents). It clamps now.
- **Sanitized HTML** (what the preview shows), against DOMPurify in a document parse: unclosed `<b>`
  or `<a>` now reopen in the next block (the list of active formatting elements and the adoption
  agency algorithm); `</div>` and other block end tags close what's open inside them; table parts
  outside a table are dropped and stray text in a table moves before it (foster parenting); leading
  whitespace, comments and `<!DOCTYPE>` before the body are handled as a document parse does (a
  doctype switches off quirks mode); `<script>` text follows the tokenizer's escape states; an empty
  `<pre><code></code></pre>` keeps the newline after it; DOMPurify's mutation-XSS check (removes an
  element whose text and HTML both hold `<` and a letter, `/` or `!`) is ported, including its shared
  regex's `lastIndex`. And a bug in the port's walk: after unwrapping an element it merged text nodes,
  which shifted the list and skipped the next node, so a link could miss its `rel`/`target` or a
  comment survive.
- **Harness.** jsdom 16.7's parser adapter puts foster-parented text at the end of the parent (its
  `_append` ignores the reference node); `reference.mjs` patches that so the fixtures follow the HTML
  standard and browsers. Fixtures now count as inputs of the test tasks (a new fixture reruns them).
- **Word counts in Chinese, Japanese and Thai** come from ICU on Android (`android.icu.text.BreakIterator`
  behind the text engine's `WordSegmenter`, module `engines/text-platform`); all 43 dictionary texts
  segment exactly as `Intl.Segmenter` (ICU 78) does, and their counts match the site. iOS uses
  Foundation's word enumeration. The collator now sorts Thai, Lao, New Tai Lue and Tai Viet leading
  vowels after their consonant, as ICU does (the "most used words" order).
- **Result views.** JSON Viewer shows a collapsible tree (with Text to see the JSON), the CSV table
  tools a table, CSV Charts real line, area, pie and scatter charts (bar charts and histograms stay
  bar lists).
- **Saving.** A file saved under a name that's taken got " (1)" from Android, but Recent listed the
  name asked for; it lists the real name now. An entry left by a file deleted outside MediaStore made
  Save fail with "UNIQUE constraint failed"; entries are now created already published, and a clash
  retries with "name (2).ext" and so on. "Open" after saving offers the other apps (it used to open
  Pocketkit's own chooser when Pocketkit was the only viewer, and did nothing when no app could).

- **Wide screens.** With a tool open in the side pane (tablets, unfolded foldables, phones in
  landscape), Back left the app when the list was at Home; it now closes the tool first, as on a phone.

## Known limits

- Han characters in the "most used words" list sort in code point order when two words have the
  same count; ICU sorts them by radical and stroke. They differ for about 480 of the 21,000 common
  ideographs (0.3% of random Han word pairs in the fixtures).
- iOS word counts for Chinese, Japanese and Thai use Apple's segmenter, which can differ from ICU's.
- The HTML sanitizer follows the "in body" rules of the HTML standard, with foster parenting; the
  separate table insertion modes are approximated (marked's own tables are always well formed).
- Masking reference links in a paragraph still runs one regex pass per match, but only when the
  document defines reference links; a single huge paragraph with thousands of them would be slow.
- No wave-1 tool is long-running, so the long-job service isn't reachable yet (`FilePathsTest`
  asserts this). It gets exercised with the first long-running tool in wave 2.
- A Quick Settings tile tap sent from the shell (`cmd statusbar click-tile`) reaches the tile only
  after SystemUI binds it, too late to time in a test: `ScreensTest` routes the tile's intent itself,
  and the tile was checked by hand (it opens the chosen tool).
