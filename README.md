# LookUp

A lightweight, minimalist Android popup dictionary built with **Kotlin**, **Jetpack Compose**, **Material 3**, and **Room + SQLite FTS5** (~1.3 MB release APK).

## Features

- **System Selection Menu Popup (`LookUp`):** Highlight any word in browsers, PDF readers, Twitter/X, Anki, or messaging apps and tap **LookUp** to view definitions in a draggable Material 3 bottom sheet without leaving your current app.
- **Online Wiktionary + Automatic Offline Fallback:** Queries Wiktionary online when connected (automatically caching looked-up words) and seamlessly falls back to local offline dictionaries when offline.
- **One-Tap Offline Dictionaries (`reader.dict`):** Download compact offline Wiktionary packs with etymology, inflected forms, and variants (English, French, Spanish, German, Italian, Portuguese, Russian, Chinese, Japanese, Greek, Swedish, Romanian, Lithuanian, Norwegian, Esperanto) directly inside **Settings → Offline dictionaries**.
- **On-Demand Translation:** Tap the **Translate** button in the top-right of any entry or popup to translate into your preferred default language (configurable in Settings).
- **Custom File Imports:** Supports importing local `reader.dict` (`.zip`), Wiktionary (`.jsonl`/`.jsonl.gz`), JSON, CSV/TSV, SQLite (`.db`), and StarDict (`.ifo`/`.idx`/`.dict`) files.
- **Fast & Minimal:** Sub-10ms local FTS5 lookups, Material You dynamic color (Android 12+), full Arabic/English RTL/LTR support, and zero heavy dependencies or WebViews.

## Tech Stack

- **Language:** Kotlin 2.0
- **UI:** Jetpack Compose + Material 3 (Dynamic Color, `ModalBottomSheet`)
- **Database:** Room + SQLite FTS5 (`bm25()` ranked search with FTS4 fallback)
- **Architecture:** Clean MVVM with Coroutines & `StateFlow`
- **Compatibility:** `minSdk 26` (Android 8.0) → `targetSdk 35` (Android 15)

## Building Locally

```bash
./gradlew testDebugUnitTest assembleDebug
```

### Signed Release Build

Create a `keystore.properties` file in the project root (excluded from Git via `.gitignore`):

```properties
storeFile=/path/to/your-release-key.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=YOUR_KEY_ALIAS
keyPassword=YOUR_KEY_PASSWORD
```

Then run:

```bash
./gradlew assembleRelease
```

The minified APK will be generated at `app/build/outputs/apk/release/app-release.apk`.

## Data Attribution

- Online definitions are powered by [Wiktionary](https://www.wiktionary.org/) (CC BY-SA 4.0).
- Offline dictionary packs are provided by [reader.dict](https://www.reader-dict.com/) (`BoboTiG/ebook-reader-dict`, derived from Wiktionary under CC BY-SA 4.0).

## License

This project is licensed under the [MIT License](LICENSE).
