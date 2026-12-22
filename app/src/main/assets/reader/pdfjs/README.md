# pdf.js (vendored)

Mozilla pdf.js **5.4.624**, legacy build, from the npm package `pdfjs-dist@5.4.624`
(sha512 checked against the registry). Apache-2.0, see `LICENSE`.

Why this version: the legacy build of 5.4.x targets Chrome 110+, so it runs in the
Android System WebView of Android 7 (last version Chromium 119). 6.x needs Chrome 125+.

Only `pdf.min.mjs` and `pdf.worker.min.mjs` are used, to read each page's text and its
position for the selectable text layer. Pages themselves are drawn by Android's PdfRenderer.
`text_layer.css` is the text-layer part of pdf.js's `web/pdf_viewer.css`, trimmed.
