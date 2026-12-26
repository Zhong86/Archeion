# Developing Archeion

Archeion is a Kotlin Android app (minSdk 24, Android 7.0) with no backend: books, highlights
and notes live in the app's own storage and SQLite database.

## Build and run

- **Android Studio:** open the project folder, let Gradle sync (wrapper: Gradle 9.9.4, Android
  Gradle Plugin 9.4.1), then run the `app` configuration on an emulator or device.
- **Command line:**
  - Build a debug APK: `./gradlew assembleDebug`
  - Install it: `adb install -r app/build/outputs/apk/debug/app-debug.apk`
    (on Samsung phones with Secure Folder add `--user 0`)
  - Unit tests: `./gradlew :app:testDebugUnitTest`
  - Lint, which also flags APIs newer than Android 7: `./gradlew :app:lintDebug`

## Making a release

Releases are GitHub Releases with a signed APK, which Obtainium installs and updates from.

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`. Android only installs an
   update with a higher `versionCode`; Obtainium compares `versionName` with the release tag.
2. Build the signed APK: `./gradlew assembleRelease`
3. Give the APK its release name and publish it under a matching tag, for example for 0.3.0:

   ```bash
   cp app/build/outputs/apk/release/app-release.apk archeion-0.3.0.apk
   gh release create v0.3.0 archeion-0.3.0.apk --title "Archeion 0.3.0" --notes "What's new…"
   ```

Release builds are signed with the key named in `keystore.properties` (project root). That file
and the keystore stay out of git. Keep both backed up together: every update must be signed with
the same key, or it won't install over the existing app. Without `keystore.properties`, release
builds are produced unsigned.

## Android 7 constraints

- **Dependencies** are pinned in `gradle/libs.versions.toml`. Before bumping one, check its
  minSdk is still 24 or lower; the manifest merger fails the build if it isn't.
- **Reader scripts** (`app/src/main/assets/reader/`) have no build step. Keep them to what
  Chromium 119 supports, the newest WebView on Android 7.
- **pdf.js** is vendored at 5.4.624 (legacy build), whose floor is Chrome 110. pdf.js 6.x
  needs Chrome 125. See `app/src/main/assets/reader/pdfjs/README.md`.
- **No network:** the app has no INTERNET permission, so books can't load remote content.

## Known technical limits

- Scanned PDFs have no text layer, so their text can't be selected. PDFs in Chinese, Japanese
  or Korean may need pdf.js's CMap files, which aren't bundled yet.
- DOCX covers common formatting only: no footnotes, text boxes, columns or page layout.
  Legacy `.doc` is not supported.
- Highlights are stored as character offsets within a chapter (or PDF page). Editing a book
  file outside the app can shift them.
