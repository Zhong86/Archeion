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

## Releases (Obtainium)

Install and update through [Obtainium](https://github.com/ImranR98/Obtainium) by adding
`https://github.com/Zhong86/Archeion`. Each GitHub release carries a signed APK.

To make a release:

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Build: `./gradlew assembleRelease` (signed with the key named in `keystore.properties`).
3. Publish, tagging with the same version:
   `gh release create v0.2.0 app/build/outputs/apk/release/app-release.apk#archeion-0.2.0.apk`

Release signing needs `keystore.properties` and the keystore it names. Both stay out of git;
keep them backed up together, because every update must be signed with the same key.

## How it is built

| Layer | Where | Notes |
|---|---|---|
| UI | `ui/library`, `ui/reader` | Views + ViewBinding, one activity per reader |
| Domain | `domain` | `Book`, `Locator`, annotations, settings, `ImportBooks` |
| Data | `data` | Plain SQLite (`ArcheionDb`), app-private files, SharedPreferences |
| Formats | `format` | `BookParser` for metadata; `WebPublication` for HTML-rendered books |

- **PDF** pages are drawn by the platform `PdfRenderer` (one thread per document) and shown in a
  WebView (`assets/reader/pdf-viewer.*`) with Mozilla **pdf.js** laying the page's text over each
  image as an invisible, selectable layer, so PDF text can be highlighted and noted like EPUB.
  pdf.js 5.4.624's legacy build is vendored in `assets/reader/pdfjs/` (see its README); 6.x
  needs Chrome 125, too new for Android 7. Pinch to zoom.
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

- Scanned PDFs have no text layer, so their text can't be selected or noted. PDFs in Chinese,
  Japanese or Korean may need pdf.js's CMap files, which aren't bundled yet.
- DOCX covers common formatting only: no footnotes, text boxes, columns or page layout.
  Legacy `.doc` is not supported.
- Highlights are stored as text offsets within a chapter. Editing a book file
  outside the app can shift them.
