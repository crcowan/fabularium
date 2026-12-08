# Fabularium

Fabularium is a free, ad-free, open-source **Interactive Fiction (IF) player** for Android phones and tablets. It implements Andrew Plotkin's **Glk 0.7.5** specification alongside a native multi-interpreter engine (inspired by **Gargoyle**) and a modern **Jetpack Compose / Material 3** interface supporting portrait/landscape phones, tablets, foldables, hardware keyboards, and Screen Readers / TalkBack.

> **Note on games:** Fabularium includes no bundled story files. You can download thousands of free Interactive Fiction works from the [Interactive Fiction Database (IFDB)](https://ifdb.org/) and the [IF Archive](https://www.ifarchive.org/), then import them directly into your library.

---

## Supported Formats & Interpreters

Fabularium plays most major Interactive Fiction formats offline:

- **Z-Machine** (`.z1`–`.z8`, `.zblorb`, `.zlb`, `.dat`) via *Bocfel* / *Frotz* / *Nitfol*
- **Glulx** (`.ulx`, `.gblorb`, `.glb`, `.blb`) via *Glulxe* / *Git*
- **TADS 2 & TADS 3** (`.gam`, `.t2`, `.t3`)
- **ADRIFT 3.8–5.0** (`.taf`) via *Bebek* (Android JVM port) and **ADRIFT 3.9–4** via *SCARE*
- **Hugo**, **Alan 2 & 3**, **AGT** (*AGiliTy*), **AdvSys**, **JACL**, **Level 9**, **Magnetic Scrolls**, **Scott Adams** (*ScottFree*), **Quest / ASLX** (*Geas*), and **HTML / Twine** stories (`.html`, `.htm`)

*(Blorb multimedia illustrations and sound — Ogg, AIFF, ModPlug — are supported when bundled in `.blb` / `.zblorb` / `.gblorb` story files.)*

---

## Key Features

- **Adaptive Library & Metadata:** Bottom navigation bar on phones and Navigation Rail + two-pane detail layout on tablets; search, sort, `.zip` extraction, Storage Access Framework (SAF) story/folder import, and on-demand cover art, blurb, and resource downloads (manuals, maps, hints) from **IFDB**.
- **Built-in Pure-Text Compact Keyboard:** Clutter-free 4-row QWERTY keyboard with no emoji, GIF, or extra toolbar bloat:
  - **Offline Glide (Swipe) Typing:** Spatial + corner-aware swipe decoder with `320 ms` fading trail ribbon, live previews while dragging, and double-letter dwell support (e.g., lingering slightly at the end distinguishes `off` from `of` or `inn` from `in`).
  - **Alternative-Words & Tap Autocomplete Bar:** Dedicated strip right above the letter keys showing up to 5 ranked candidates—tap any alternative to swap the inserted word in place, or tap `2+` letters for instant prefix completions.
  - **Built-In Game Vocabulary Hints:** Automatically extracts parser dictionaries directly from Z-machine / Blorb (`ZCOD`), TADS 2, and TADS 3 binaries alongside visible transcript text, `.gmp` room names, and session `<verb, noun>` command history bigrams so story-specific spells and nouns rank cleanly.
- **Quick Chips, History & Tap-to-Insert:** Customizable docked action chips (`LOOK`, `INV`, `N/S/E/W`, `EXAM`, `TAKE`, `UNDO`…), command history dropdown, optional **Tap transcript word to insert**, and press-any-key / menu shortcuts for `evtype_CharInput` prompts.
- **Interactive GUEmap Mapper (`.gmp`):** View, create, auto-follow, and edit GUEmap 1.x/2.x binary maps directly inside the player (`Top & Bottom`, `Side by Side`, or `Hidden` split modes on tablets), with **Visited** fog-of-war, **Follow** tracking, tap-to-inspect room notes/hints, tap-to-auto-walk across explored rooms, and **Save As** to protect downloaded community maps.
- **In-App Docs, Audio/TTS & Saves:** Built-in viewer for downloaded/local manuals, PDFs, HTML, Markdown, and images; optional turn-by-turn **Text-to-Speech**; per-IFID isolated save management with SAF import/export.

---

## How to Use Fabularium

### 1. Import & Organize Stories
1. Open the **Library** tab and use the import menu to add story files (`.z5`, `.zblorb`, `.gblorb`, `.ulx`, `.t3`, `.gam`, `.taf`, `.zip`, etc.) or scan an entire folder, or use the **Files** workspace tab to manage local folders and add stories manually.
2. Select a story to fetch metadata and cover art from **IFDB**, download linked manuals/maps/hints, or import/export `.sav` / `.qzl` save files.
3. Tap **Play** to start the interpreter.

### 2. Playing Commands & Keyboard Controls
- **Tap or Swipe:** With **Compact pure-text keyboard** enabled (default), tap letters with two thumbs or swipe smoothly across letters to glide-type words.
- **Swap Wrong Words in One Tap:** After swiping a word, check the candidate bar directly above the `Q–P` row—tap any alternative word to replace what was committed in place. Candidates highlighted with an accent dot match the active game's dictionary or current scene.
- **Prefix Autocomplete & Context Hints:** When tapping `2+` letters (`ma`, `cy`), tap a completion on that same bar to finish the word. When idle (or after a verb like `take ` / `open `), the bar suggests contextual nouns and recent command pairs.
- **Switch Keyboard Mode Quickly:** **Long-press** the keyboard show/hide toggle button next to the **Send** button to flip immediately between Fabularium's compact keyboard and your Android system IME (e.g., Gboard, SwiftKey, or non-Latin input methods).

### 3. Using the Interactive Map
1. Tap the **Map (pin)** icon in the player top bar to open or auto-create a `.gmp` map for the active story.
2. **View Mode:** Pan/pinch to explore; tap any room node to pop up its full room name and notes/hints, anchor your current room, or auto-walk step by step to an explored room.
3. **Edit Mode:** Toggle **Edit** to add rooms, link directional or vertical (`UP`/`DOWN`/`IN`/`OUT`) passages, edit notes, undo changes, or **Save As** a custom copy without overwriting an original downloaded map.
4. **Split Layout:** On tablets and foldables, switch between **Top & Bottom**, **Side by Side**, or **Hidden** directly from the map toolbar, and drag the divider handle to resize.

---

## Recommended Hints & Tips

- **Distinguish Double Letters While Swiping:** Pause briefly (`~90–160 ms`) on the target letter before lifting or turning (e.g., linger slightly on `f` for `off` vs brisk lift for `of`), or simply tap the alternate candidate directly above the top row.
- **Save Typing With Quick Chips & Tap-Word-to-Insert:** Enable **Tap transcript word to insert** in **Settings → Keyboard & Gameplay Input** so tapping unfamiliar object names directly in the story text drops them onto your command line—great when paired with quick chips like `EXAM` and `TAKE`.
- **Use Built-In Dictionary Boosts to Your Advantage:** For Z-machine, Blorb, and TADS 2/3 games, obscure spells or proper nouns (like `xyzzy`, `frotz`, `mailbox`, `cyclops`) are preloaded from the game file even before they appear on screen—swipe or tap 2 letters to pull them up quickly.
- **Protect Downloaded Walkthrough Maps:** Edit freely after opening a community `.gmp` file; if you decide to keep your annotations, use **Save As** to store a separate writable copy in that story's `maps/` folder.
- **Switch Layouts by Orientation:** On tablets in **portrait**, **Top & Bottom** keeps story lines wide while leaving the map visible above; in **landscape**, **Side by Side** maximizes reading height.
- **Maximize Story Space on Hardware Keyboards:** Pair a Bluetooth/USB keyboard—Up/Down arrows cycle command history automatically, and the soft keyboard stays hidden cleanly.
- **Save & Quit Gracefully:** Prefer typing `save` and `quit` in-game rather than force-closing so interpreters flush transcripts and save states cleanly.

---

## Building from Source

- **Toolchain (`gradle/libs.versions.toml` & `app/build.gradle.kts`):**
  - Android Gradle Plugin `9.5.3`, Gradle `9.9.3`, Kotlin `2.4.21`
  - `compileSdk 36`, `minSdk 26`, `targetSdk 36`, **JDK 17**
  - **NDK `28.2.13676358`**, **CMake `3.31.6`** (builds ABIs `armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64` with 16 KB ELF page-size alignment)
- **Commands:**
  ```bash
  ./gradlew assembleDebug
  ./gradlew testDebugUnitTest
  ```
  *(On Windows PowerShell use `.\gradlew.bat`.)*
- **Native Code Policy:** Keep native interpreter cores (`app/src/main/jni/garglk/` and `jni/utilities/`) untouched outside strictly required NDK/Clang build flags, preserving full Glk 0.7.5 compliance.

---

## Credits & Acknowledgements

Fabularium stands on the work of the original creator, open-source maintainers, and dozens of Interactive Fiction interpreter and font authors:

### Application Authors & Contributors
- **Tim Cadogan-Cowper (`tccowper` / Lux Lunae)** — Original creator of Fabularium (© 2017–2019), Android Glk 0.7.5 runtime & JNI layer, *Bebek* Android port of ADRIFT 5, original configuration system, accessibility work, and open-source GPLv2 release.
- **David Arnold (`davidar`)** — Upstream maintainer (`io.davidar.fabularium`).
- **Keltena** — Glulx completed-input echo stream fix.
- **Chris Cowan (`crcowan`)** — Modernization (`modernize/compose-ndk27`): Jetpack Compose / Material 3 UI, adaptive 4-posture layouts, NDK 28 / SDK 36 & 16 KB page-size build update, GUEmap viewer/editor/auto-follow/auto-walk integration, and the compact pure-text keyboard with offline glide typing and built-in game dictionary hints.
- **Early Testers & Feedback Credited by Tim Cadogan-Cowper:** **Vsevolod Zoubarev** (Unicode & Russian keyboard support), **Paul Jordan** (file management & input feedback), and **Kenneth Pedersen** (ADRIFT 5 / *Bebek* testing).

### Glk, Specs, Interpreters & Libraries
- **Glk 0.7.5 API Specification & Glulxe:** Andrew Plotkin
- **Gargoyle** (*multi-format Glk inspiration & interpreter collection*): Tor Andersson and contributors (GPL)
- **Treaty of Babel (`babel 0.2b`):** L. Ross Raszewski (CC BY 4.0 / Public Domain; MD5 by Aladdin Enterprises)
- **ADRIFT 5 Runner** (*ported to Android JVM as Bebek*): Campbell Wild
- **Interpreter Engines:**
  - *AdvSys* — David Michael Betz (BSD)
  - *AGiliTy* — Robert Masenten (GPL)
  - *Alan 2 & 3* — Thomas Nilsson (Artistic License 2.0)
  - *Bocfel* — Chris Spiegel (GPL)
  - *Frotz* — Stefan Jokisch (GPL)
  - *Geas* — Mark Tilford & David Jones (GPL)
  - *Git* — Iain Merrick (MIT)
  - *Glulxe* — Andrew Plotkin
  - *Hugo* — Kent Tessman (Simplified 2-Clause BSD)
  - *JACL* — Stuart Allen (GPL)
  - *Level 9* — Glen Summers, David Kinder, Alan Staniforth, Simon Baldwin & Dieter Baron (GPL)
  - *Magnetic* — Niclas Karlsson, David Kinder, Stefan Meier & Paul David Doherty (GPL)
  - *Nitfol* — Evin Robertson (GPL)
  - *SCARE* — Simon Baldwin (GPL)
  - *ScottFree* — Alan Cox (GPL)
  - *TADS 2 & 3* — Michael J. Roberts (GPL)
- **Utilities & Bundled Fonts:**
  - `named-regexp` — Anthony Trinh (Apache 2.0)
  - *Linux Libertine & Biolinum* — Philipp H. Poll (GPL with Font Exception / OFL)
  - *Liberation Fonts* — Red Hat, Inc. & Google Corporation (SIL OFL 1.1)
  - *Noto Serif* — Google Inc. (SIL OFL 1.1)
  - *Go Mono* — Bigelow & Holmes Inc. (3-Clause BSD)
  - Metadata & community standards via **IFDB**, **IF Archive**, and the **GUEmap** `.gmp` format.

---

## License

Fabularium is free software distributed under the **GNU General Public License v2 (GPL-2.0)** — see [LICENSE](LICENSE) and **Settings → Open-source licenses** (`app/src/main/assets/open_source_licences.html`) for complete license texts covering every bundled component.
