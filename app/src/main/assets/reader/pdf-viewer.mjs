/*
 * The PDF reader page. Android's PdfRenderer draws each page as an image (served by the app);
 * pdf.js reads the same file only for its text and where each piece sits, and lays that out
 * as invisible, selectable text over the image. Highlights and notes then work on that text
 * like they do in EPUB: as character offsets, here counted within one page's text.
 *
 * Talks to the app through window.ArcheionPdfBridge. Written for Chromium 110+ (pdf.js's
 * legacy build has the same floor), so it runs on Android 7's last WebView.
 */
import { getDocument, GlobalWorkerOptions, TextLayer } from './pdfjs/pdf.min.mjs';

GlobalWorkerOptions.workerSrc = './pdfjs/pdf.worker.min.mjs';

const bridge = window.ArcheionPdfBridge || null;
const info = bridge ? JSON.parse(bridge.info()) : window.ARCHEION_PDF_INFO;
const XHTML_NS = 'http://www.w3.org/1999/xhtml';
const SIDE_MARGIN = 8;
const MAX_IMAGE_WIDTH = 2000;

document.documentElement.style.setProperty('--backdrop', info.backdrop || '#ece6f5');

const container = document.getElementById('pages');

/** One entry per page: its size in PDF points and its elements. */
const pages = info.pages.map(function (size, index) {
    const el = document.createElement('div');
    el.className = 'page';
    el.dataset.index = String(index);
    const img = document.createElement('img');
    img.alt = '';
    const layer = document.createElement('div');
    layer.className = 'textLayer';
    el.appendChild(img);
    el.appendChild(layer);
    container.appendChild(el);
    return { index: index, w: size[0], h: size[1], el: el, img: img, layer: layer, text: 'none', imageWidth: 0 };
});

let pageWidth = 0;

function layout() {
    pageWidth = Math.max(100, document.documentElement.clientWidth - 2 * SIDE_MARGIN);
    for (const p of pages) {
        p.el.style.width = pageWidth + 'px';
        p.el.style.height = Math.round(pageWidth * p.h / p.w) + 'px';
        // CSS px per PDF point; pdf.js scales the text layer with it.
        p.el.style.setProperty('--total-scale-factor', String(pageWidth / p.w));
    }
}

// --- Page images ---------------------------------------------------------------------

function imageWidth() {
    return Math.min(MAX_IMAGE_WIDTH, Math.round(pageWidth * (window.devicePixelRatio || 1)));
}

function showImage(p) {
    const width = imageWidth();
    if (p.imageWidth === width) return;
    p.imageWidth = width;
    p.img.src = '/pdf/page/' + p.index + '?w=' + width;
}

/** Far-away pages drop their image so long PDFs don't fill memory on old phones. */
function dropImage(p) {
    if (!p.imageWidth) return;
    p.imageWidth = 0;
    p.img.removeAttribute('src');
}

// --- Text layer ----------------------------------------------------------------------

let pdf = null;
const pdfReady = getDocument({
    url: info.pdfUrl,
    isEvalSupported: false,
    disableFontFace: true,
    // Errors only: pdf.js warns about fonts it would need for drawing, which it doesn't do here.
    verbosity: 0,
    disableRange: true,
    disableStream: true,
    disableAutoFetch: true,
}).promise.then(function (doc) {
    pdf = doc;
    return doc;
}).catch(function () {
    // Without pdf.js the pages still show; there is just no selectable text.
    return null;
});

async function showText(p) {
    if (p.text !== 'none') return;
    p.text = 'loading';
    const doc = await pdfReady;
    if (!doc) return;
    try {
        const page = await doc.getPage(p.index + 1);
        const viewport = page.getViewport({ scale: pageWidth / p.w });
        const layer = new TextLayer({
            textContentSource: page.streamTextContent({ includeMarkedContent: true, disableNormalization: true }),
            container: p.layer,
            viewport: viewport,
        });
        await layer.render();
        p.text = 'done';
        applyHighlights(p);
        if (pendingJump !== null) goToHighlight(pendingJump);
    } catch (e) {
        p.text = 'failed';
    }
}

// Load pages as they come near the screen.
const nearby = new IntersectionObserver(function (entries) {
    for (const entry of entries) {
        const p = pages[Number(entry.target.dataset.index)];
        if (entry.isIntersecting) {
            showImage(p);
            showText(p);
        } else {
            dropImage(p);
        }
    }
}, { rootMargin: '150% 0px' });

// --- Position ------------------------------------------------------------------------

let current = { page: -1, progression: 0 };

/** The page at the top third of the screen, and how far down it you are. */
function position() {
    const probe = window.scrollY + window.innerHeight / 3;
    let page = 0;
    for (const p of pages) {
        if (p.el.offsetTop <= probe) page = p.index;
        else break;
    }
    const el = pages[page].el;
    const progression = Math.min(1, Math.max(0, (window.scrollY - el.offsetTop) / el.offsetHeight));
    return { page: page, progression: progression };
}

function report() {
    const now = position();
    const changed = now.page !== current.page || Math.abs(now.progression - current.progression) > 0.01;
    current = now;
    if (changed && bridge) bridge.onPosition(now.page, pages.length, now.progression);
}

let scrollQueued = false;
window.addEventListener('scroll', function () {
    if (scrollQueued) return;
    scrollQueued = true;
    window.requestAnimationFrame(function () {
        scrollQueued = false;
        report();
    });
}, { passive: true });

function goToPage(index, progression) {
    const p = pages[Math.max(0, Math.min(index, pages.length - 1))];
    prime(p.index);
    window.scrollTo(0, p.el.offsetTop + (progression || 0) * p.el.offsetHeight);
    report();
}

/** Loads a page and its neighbours right away, without waiting for the scroll observer. */
function prime(index) {
    for (let i = index - 1; i <= index + 1; i++) {
        if (i < 0 || i >= pages.length) continue;
        showImage(pages[i]);
        showText(pages[i]);
    }
}

let resizeTimer = null;
window.addEventListener('resize', function () {
    clearTimeout(resizeTimer);
    resizeTimer = setTimeout(function () {
        const at = position();
        layout();
        for (const p of pages) if (p.imageWidth) showImage(p);
        goToPage(at.page, at.progression);
    }, 150);
});

// --- Highlights ----------------------------------------------------------------------
// [start, end) in characters over one page's text layer, in document order. Wrapping text
// in <mark> splits text nodes but keeps the text, so offsets stay valid.

/** Highlights by page: [{id, start, end, note}]. */
let highlights = {};
let pendingJump = null;

function textWalker(root) {
    return document.createTreeWalker(root, NodeFilter.SHOW_TEXT, null);
}

function offsetIn(root, container, offset) {
    const range = document.createRange();
    range.setStart(root, 0);
    range.setEnd(container, offset);
    return range.toString().length;
}

function rangeIn(root, start, end) {
    const walker = textWalker(root);
    const range = document.createRange();
    let pos = 0;
    let startSet = false;
    let node;
    while ((node = walker.nextNode())) {
        const len = node.data.length;
        if (!startSet && start < pos + len) {
            range.setStart(node, start - pos);
            startSet = true;
        }
        if (startSet && end <= pos + len) {
            range.setEnd(node, end - pos);
            return range;
        }
        pos += len;
    }
    return null;
}

function wrap(root, range, h) {
    const nodes = [];
    const walker = textWalker(root);
    let node;
    while ((node = walker.nextNode())) if (range.intersectsNode(node)) nodes.push(node);
    for (const n of nodes) {
        const s = n === range.startContainer ? range.startOffset : 0;
        const e = n === range.endContainer ? range.endOffset : n.data.length;
        if (s >= e) continue;
        let target = n;
        if (e < target.data.length) target.splitText(e);
        if (s > 0) target = target.splitText(s);
        const mark = document.createElementNS(XHTML_NS, 'mark');
        mark.setAttribute('class', h.note ? 'arch-hl arch-note' : 'arch-hl');
        mark.setAttribute('data-arch-hl', String(h.id));
        target.parentNode.insertBefore(mark, target);
        mark.appendChild(target);
    }
}

function unwrap(id) {
    const marks = document.querySelectorAll('mark.arch-hl[data-arch-hl="' + id + '"]');
    for (const mark of marks) {
        const parent = mark.parentNode;
        while (mark.firstChild) parent.insertBefore(mark.firstChild, mark);
        parent.removeChild(mark);
        parent.normalize();
    }
}

function applyHighlights(p) {
    if (p.text !== 'done') return;
    for (const h of highlights[p.index] || []) {
        if (p.layer.querySelector('mark[data-arch-hl="' + h.id + '"]')) continue;
        const range = rangeIn(p.layer, h.start, h.end);
        if (range) wrap(p.layer, range, h);
    }
}

/** Replaces all highlights with [{id, page, start, end, note}]. */
function setHighlights(list) {
    for (const mark of document.querySelectorAll('mark.arch-hl')) unwrap(mark.getAttribute('data-arch-hl'));
    highlights = {};
    for (const h of list) (highlights[h.page] = highlights[h.page] || []).push(h);
    for (const p of pages) applyHighlights(p);
}

function addHighlight(h) {
    (highlights[h.page] = highlights[h.page] || []).push(h);
    applyHighlights(pages[h.page]);
}

function removeHighlight(id) {
    for (const page of Object.keys(highlights)) {
        highlights[page] = highlights[page].filter(function (h) { return h.id !== id; });
    }
    unwrap(id);
}

function setNoteMark(id, hasNote) {
    for (const page of Object.keys(highlights)) {
        for (const h of highlights[page]) if (h.id === id) h.note = hasNote;
    }
    for (const mark of document.querySelectorAll('mark.arch-hl[data-arch-hl="' + id + '"]')) {
        mark.setAttribute('class', hasNote ? 'arch-hl arch-note' : 'arch-hl');
    }
}

/** Scrolls to a highlight; if its page's text isn't laid out yet, goes to the page first. */
function goToHighlight(id) {
    const mark = document.querySelector('mark.arch-hl[data-arch-hl="' + id + '"]');
    if (mark) {
        pendingJump = null;
        const top = mark.getBoundingClientRect().top + window.scrollY;
        window.scrollTo(0, Math.max(0, top - window.innerHeight / 3));
        report();
        return;
    }
    pendingJump = id;
    for (const page of Object.keys(highlights)) {
        if (highlights[page].some(function (h) { return h.id === id; })) goToPage(Number(page), 0);
    }
}

/**
 * The selection as {page, start, end, text, progression}; {error: 'pages'} when it spans
 * pages (each note belongs to one page); null when there is none.
 */
function selectionInfo() {
    const selection = window.getSelection();
    if (!selection || selection.isCollapsed || !selection.rangeCount) return null;
    const range = selection.getRangeAt(0);
    const startLayer = layerOf(range.startContainer);
    const endLayer = layerOf(range.endContainer);
    if (!startLayer) return null;
    if (startLayer !== endLayer) return { error: 'pages' };
    const text = range.toString();
    if (!text.trim()) return null;
    const page = Number(startLayer.parentNode.dataset.index);
    const el = pages[page].el;
    const top = range.getBoundingClientRect().top + window.scrollY - el.offsetTop;
    return {
        page: page,
        start: offsetIn(startLayer, range.startContainer, range.startOffset),
        end: offsetIn(startLayer, range.endContainer, range.endOffset),
        text: text,
        progression: Math.min(1, Math.max(0, top / el.offsetHeight)),
    };
}

function layerOf(node) {
    const el = node.nodeType === Node.ELEMENT_NODE ? node : node.parentElement;
    return el ? el.closest('.textLayer') : null;
}

function clearSelection() {
    const selection = window.getSelection();
    if (selection) selection.removeAllRanges();
}

let selectionTimer = null;
let hadSelection = false;
document.addEventListener('selectionchange', function () {
    clearTimeout(selectionTimer);
    selectionTimer = setTimeout(function () {
        const selection = window.getSelection();
        const has = !!selection && !selection.isCollapsed;
        if (has !== hadSelection && bridge) bridge.onSelectionChanged(has);
        hadSelection = has;
    }, 150);
});

document.addEventListener('click', function (e) {
    const mark = e.target && e.target.closest ? e.target.closest('mark.arch-hl') : null;
    if (mark && bridge) bridge.onHighlightTapped(Number(mark.getAttribute('data-arch-hl')));
});

// --- Start ---------------------------------------------------------------------------

layout();
for (const p of pages) nearby.observe(p.el);
const start = info.start || { page: 0, progression: 0 };
goToPage(start.page, start.progression);

window.archeionPdf = {
    goToPage: goToPage,
    setHighlights: setHighlights,
    addHighlight: addHighlight,
    removeHighlight: removeHighlight,
    setNoteMark: setNoteMark,
    goToHighlight: goToHighlight,
    selectionInfo: selectionInfo,
    clearSelection: clearSelection,
};

if (bridge) bridge.onReady();
