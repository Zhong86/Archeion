<p align="center">
  <img src="app/src/main/ic_launcher-playstore.png" width="120" alt="Archeion logo">
</p>

<h1 align="center">Archeion</h1>

<p align="center">
  A calm, private e-book reader for Android.<br>
  Read EPUB, PDF and Word books, highlight what matters, and keep your notes in one place.
</p>

<p align="center">
  <a href="https://github.com/Zhong86/Archeion/releases/latest"><b>Download the latest version</b></a>
  &nbsp;·&nbsp; Android 7.0 or newer &nbsp;·&nbsp; Free
</p>

---

## Features

- **Read your books:** EPUB, PDF and Word (`.docx`) files, with their pictures and formatting.
- **Highlight and take notes:** select any text, then highlight it or add a note to it.
- **All your notes in one place:** the Notes tab gathers every note, grouped by book and
  chapter, and **Show in book** takes you straight back to the page.
- **Read like a real book:** turn pages, jump around with the table of contents, add bookmarks,
  and see real page numbers when the book includes them.
- **Make it comfortable:** change text size, margins and page colour (Light, Sepia or Dark),
  and switch the app between light and dark mode.
- **PDFs look like the original:** pinch to zoom, and select PDF text to highlight or note it.
- **Pick up where you left off:** every book opens at the page you were on, and your library
  shows how far you are.
- **Private and offline:** no account, no internet, no ads, no tracking. Your books, highlights
  and notes never leave your phone.

## Install

### Option 1: with Obtainium (recommended, keeps the app up to date)

[Obtainium](https://github.com/ImranR98/Obtainium) installs apps straight from their
GitHub page and tells you when there's a new version.

1. Install Obtainium on your phone.
2. Open it, tap **Add App**, paste `https://github.com/Zhong86/Archeion` and tap **Add**.
3. Tap **Install**. From now on, Obtainium lets you know when an update is ready.

### Option 2: download the app file

1. On your phone, open the
   [latest release](https://github.com/Zhong86/Archeion/releases/latest) and tap the file
   ending in `.apk` (for example `archeion-0.2.0.apk`).
2. Open the downloaded file. If Android asks, allow your browser or Files app to install apps.
3. Tap **Install**. If Google Play Protect says the app is unrecognised, tap
   **More details › Install anyway** (Archeion isn't on the Play Store).

To update, install the newer file the same way. Your books and notes stay.

## Getting started

1. In **Library**, tap **Import** and pick books from your phone.
2. Tap a book to open it. Tap the left or right edge of the page, or swipe, to turn pages.
3. To highlight or take a note, press and hold a word, adjust the selection, then tap
   **Highlight** or **Add note**.
4. Open the **Notes** tab to see, edit or delete your notes.

## Good to know

- **Archeion keeps its own copy of each book you import**, so the book still opens if you
  move or delete the original file. Removing a book from the library deletes that copy only,
  never your original.
- **Uninstalling the app deletes your highlights and notes.** There's no backup or export yet.
- **Scanned PDFs** (photos of pages) have no text to select, so they can be read but not
  highlighted.
- **Older Word files** (`.doc`) aren't supported. Save them as `.docx` first.
- **Got a test version sent to you directly?** Uninstall it before installing from here.
  Android won't update across the two, and uninstalling removes that version's notes.

---

Building Archeion yourself or making a release? See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

PDF text selection uses [pdf.js](https://github.com/mozilla/pdf.js) by Mozilla (Apache 2.0).
