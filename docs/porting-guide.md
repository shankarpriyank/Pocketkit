# Porting a Jellykit tool to a Pocketkit engine

Pocketkit is a personal, sideloaded Android app (Kotlin Multiplatform, Compose Multiplatform UI) that
rebuilds the tools of jellykit.site as native Kotlin. Every port is written **test-first**, with the
site's own JavaScript as the reference answer. A tool appears in the app only once its engine exists
and its parity tests pass.

> **Private.** Jellykit publishes no license. The local copy of the site stays on this laptop. This
> project, with what's extracted from the site, lives only here and in the private GitHub repo
> `shankarpriyank/Pocketkit`: never make that public, never upload it anywhere else, and keep the
> harness offline (no network calls).

## Where things are

| Path | What it is |
|---|---|
| `~/Projects/jellykit-local/README.md` | How the local copy is organised. Read it first. |
| `~/Projects/jellykit-local/readable/chunks/` | Every JS chunk, prettified (minified names). |
| `~/Projects/jellykit-local/readable/tool-chunk-map.json` | For each of the 547 tools: its implementation (`impl`) and the chunk files holding its code (the last one usually holds the tool's own UI and logic). |
| `~/Projects/jellykit-local/readable/tool-registry.json` | 445 parsed registry entries: name, category, priority, featured, impl, accepts. |
| `~/Projects/jellykit-local/readable/chunks/1df2bk56bfhqj.js` | The registry itself, including each tool's `preset` and the factory helpers (for example `er("camel-case", ...)`) that build the 102 small tools without their own chunk. |
| `core/engine-api/src/commonMain/kotlin/app/pocketkit/engine/` | The contract: `ToolEngine`, `ToolSpec`, `ToolInput`, `ToolResult`, `Options`, `RandomSource`, `JsNumbers`. **Do not edit it**; if something is missing, work around it in your module and say so in your report. |
| `engines/<family>/src/commonMain/kotlin/app/pocketkit/engines/<family>/...` | Engine code. |
| `engines/<family>/src/jvmTest/kotlin/app/pocketkit/engines/<family>/...` | Parity tests. |
| `parity/harness/<impl>/` | Node harness: the reference functions extracted from the chunk, and the script that writes fixtures. |
| `parity/fixtures/<impl>/*.json` | Generated fixtures: input, options, expected output. Tests read them through the `pocketkit.fixtures` system property. |
| `tools/sandbox/make-sandbox.sh` | Makes a standalone Gradle build for one port (see below). |

## The steps

1. **Find the tools.** In `tools/registry/registry.json` (generated from the site's registry), list
   every tool whose `impl` is yours, with its `preset` and `accepts`. Porting one implementation
   covers all its presets. **Don't take impls from `tool-chunk-map.json`:** it can't read the factory
   helpers, so it wrongly lists the 102 factory-built tools as their own impls (it shows 261 impls;
   the site has 161). For example `camel-case` is really `case-converter` with `{ case: "camel" }`,
   and `remove-duplicate-lines` is `text-cleaner` with `{ ops: "dedupeLines" }`. The chunk map is
   still the right place to find which chunk files hold an impl's code.
2. **Extract the reference.** Read the tool's chunk and copy the pure functions that compute results
   (for example `generatePassword`, `entropyBits`, `crackTime`) into `parity/harness/<impl>/reference.mjs`.
   Give them readable names, but keep their logic byte-for-byte. Leave out UI code.
3. **Generate fixtures.** `parity/harness/<impl>/harness.mjs` runs each function over a grid of inputs
   and options (normal cases, edge cases, empty input, unicode, huge numbers, every preset) and writes
   JSON to `parity/fixtures/<impl>/`. Run it with `node`. Aim for dozens to hundreds of cases.
4. **Write failing Kotlin tests** that load the fixtures and compare. Commit to exact matches.
5. **Port until green**: readable names, real types, idiomatic Kotlin. The tests prove it still matches.
6. **Prove it is common Kotlin**: `./gradlew :engine:compileKotlinIosArm64` in your sandbox.

### Random tools

Replace `crypto.getRandomValues` (and `Math.random`, if used) in the harness with a fixed byte stream,
store that stream in the fixture as hex, and feed the same bytes to the Kotlin port through
`FixedRandomSource`. Outputs must match character for character. The shipped app uses
`secureRandomSource()`. If the site uses `Math.random`, map it to bytes in a documented way in both
harness and port (for example, 4 bytes little-endian divided by 2^32).

### Numbers

JavaScript prints numbers differently from Kotlin. Use `JsNumbers.jsToString`, `jsToFixed`,
`jsToPrecision` and `jsToLocaleString` (en-US) wherever the site turns a number into text.

### Regex

The site uses JavaScript regex; Kotlin regex follows Java's rules on JVM. Keep patterns to the shared
subset where you can, and test the cases the tool actually uses.

## Rules for engine code

- `commonMain` only: Kotlin stdlib, kotlinx-coroutines (already available through engine-api).
  No `java.*`, no `android.*`.
- A library is allowed only if it is pure Kotlin Multiplatform with jvm, iosArm64 and
  iosSimulatorArm64 artifacts, and porting by hand would be unreasonable (a full Markdown or YAML
  parser, say). Add it to your sandbox only; list its exact coordinates and version in your report.
- In tests you may use `kotlinx-serialization-json` (`Json.parseToJsonElement`); there is no
  serialization compiler plugin, so don't use `@Serializable`.
- Each engine implements `ToolEngine` with `implId` equal to the site's implementation id.
- Option keys equal the site's preset keys, so `Options.merge(spec, preset, user)` applies presets
  directly. If a preset changes which options make sense (a PIN generator hides "Symbols"),
  return a different `ToolSpec` from `spec(preset)`.
- Throw `ToolException(ToolError.InvalidInput(message, line, column))` for bad input the person can fix.
- Expose your engines as one list in your own file, for example
  `val securityEngines: List<ToolEngine> = listOf(PasswordGeneratorEngine())`.
  Random engines take a `RandomSource` constructor parameter defaulting to `secureRandomSource()`.

## Writing the spec: the design's patterns

Every tool uses one layout: input, options, result, then Save, Share or Copy. `ToolLayout` picks the
variation. Copy is warm, plain and short. Examples from the approved design:

- **Text** (Word Counter): a text box with Paste and Clear; "Counts as you type"; metrics tiles
  248 Words, 1,412 Characters, 14 Sentences, 4 Paragraphs, 1 min Reading, 2 min Speaking; a
  "Most used words" bar list. `RunMode.Live`. Result: `ToolResult.Text` or `Report` with a
  `SectionStyle.Metrics` section and a `SectionStyle.Bars` section.
- **Generator** (Password Generator): the result on top in mono (`k7#Vq2!mRz9@Lp4&wXe8`), a strength
  meter "Very strong · 129 bits · would take centuries to guess", then options: Length slider (20),
  toggles "Capital letters A–Z", "Small letters a–z", "Numbers 0–9", "Symbols ! @ # $ % &",
  "Skip look-alikes: No l, 1, O or 0". Buttons Copy and New. `RunMode.Live`.
- **Code** (JSON Formatter): a chip "Valid JSON · 10 lines · 214 bytes", the formatted code with line
  numbers, options "Indent: 2 spaces / 4 spaces / Tab / Minify" and "Sort keys A–Z". Copy, Save as
  file, Share. Invalid input is a `ToolError.InvalidInput` with line and column.
- **Calculator** (Unit Converter): category chips (Length, Weight, Temperature, Volume, Speed),
  from and to unit dropdowns with a swap button, the value, a big result (3.107) and a table
  "5 kilometres is also: metres 5,000 · feet 16,404 · yards 5,468 · nautical miles 2.70".
- **Image** (QR Code Generator): type chips (Text or link, Wi-Fi, Contact), fields, a live preview,
  a note "Scans from up to about 1 m away", Colour and Export size (1024 × 1024 px). Save image,
  Copy image, Share. Result: `ToolResult.Image` with the final pixels.
- **Report** (Image Metadata), **Files** (Image Compressor, Merge PDF): file tools, later waves.

## The sandbox

The main project also builds Android modules, so ports build in their own small Gradle build that
points at the real source folders (and keeps its build output to itself):

```bash
tools/sandbox/make-sandbox.sh <scratch-dir>/sandbox-<impl> \
  engines/<family>/src/commonMain/kotlin/app/pocketkit/engines/<family>/<pkg> \
  engines/<family>/src/jvmTest/kotlin/app/pocketkit/engines/<family>/<pkg>
cd <scratch-dir>/sandbox-<impl> && ./gradlew :engine:jvmTest
```

Point the sandbox at **your own package folder** only, so a port running beside yours in the same
module never breaks your build.
