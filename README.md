# Archeion

An offline e-book reader for Android 7.0+ (API 24) that reads **EPUB**, **PDF** and **DOCX**.

## Open and run

1. In Android Studio, choose **File › Open** and select this folder. Gradle syncs using the
   wrapper (Gradle 9.9.4, Android Gradle Plugin 9.4.1, JDK 17+).
2. Create an emulator with **API 24** (Android 7.0) in Device Manager, or plug in a device.
3. Run the `app` configuration.
4. Tap **Import** and pick EPUB, PDF or DOCX files. To get files onto an emulator, drag them
   onto its window (they land in Downloads).

Unit tests: `./gradlew :app:testDebugUnitTest`. Lint (flags APIs newer than Android 7):
`./gradlew :app:lintDebug`.

## How it is built

| Layer | Where | Notes |
|---|---|---|
| UI | `ui/library`, `ui/reader` | Views + ViewBinding, one activity per reader |
| Domain | `domain` | `Book`, `Locator`, annotations, settings, `ImportBooks` |
| Data | `data` | Plain SQLite (`ArcheionDb`), app-private files, SharedPreferences |
| Formats | `format` | `BookParser` for metadata; `WebPublication` for HTML-rendered books |

- **PDF** renders through the platform `PdfRenderer` on one thread per document. Tap a page to zoom.
- **EPUB** is read straight from the zip. Chapters are shown in a WebView fed by
  `PublicationServer`, which answers every request from the book on a fixed https origin.
  `assets/reader/reader.css` paginates with CSS columns, and `reader.js` handles taps
  (left/right third turns the page, middle shows the menu), swipes, links and highlights.
- **DOCX** is converted to XHTML sections (`DocxConverter`) and shown by the same reader.

## Android 7 constraints

- **Dependencies:** runtime dependencies are pinned in `gradle/libs.versions.toml`. Before bumping
  one, check that its minSdk is still 24 or lower; the manifest merger fails the build if it isn't.
- **reader.js:** this script has no build step. Keep it to what Chromium 119 supports, since
  that is the newest WebView on Android 7.
- **No network:** the app has no INTERNET permission, so books can't load remote content.

## Known limits

- PDF has no text selection, search or highlights. `PdfRenderer` only produces images.
- DOCX covers common formatting only: no footnotes, text boxes, columns or page layout.
  Legacy `.doc` is not supported.
- Highlights are stored as text offsets within a chapter. Editing a book file
  outside the app can shift them.
