/*
 * Paginates the current document and talks to the app through window.ArcheionBridge.
 * Kept to syntax and APIs that Chromium 119 (the last WebView for Android 7) supports;
 * there is no build step, so do not use newer features here.
 */
(function () {
    'use strict';

    var bridge = window.ArcheionBridge || null;
    var root = document.documentElement;
    var state = { page: 0, count: 1, ready: false };

    function scroller() {
        return document.scrollingElement || root;
    }

    /** Exact (possibly fractional) page width; innerWidth is rounded and drifts over pages. */
    function pageWidth() {
        return root.getBoundingClientRect().width || window.innerWidth;
    }

    function measure() {
        // scrollWidth is an integer, so allow for rounding before counting a partial last page.
        state.count = Math.max(1, Math.ceil(scroller().scrollWidth / pageWidth() - 0.05));
    }

    function show(page) {
        state.page = Math.max(0, Math.min(page, state.count - 1));
        scroller().scrollLeft = state.page * pageWidth();
        report();
    }

    function report() {
        if (!bridge || !state.ready) return;
        bridge.onPageChanged(state.page, state.count, markerLabel(markers.page), markerLabel(markers.section));
    }

    // --- Where you are: original page numbers and contents sections --------------------
    // The app passes, for this document, where each original page begins (from the book's
    // page list) and where each contents entry begins, plus what carries in from earlier
    // documents. The label in effect is the last one that began on or before this screen page.

    var markers = {
        page: { list: [], carried: '' },
        section: { list: [], carried: '' }
    };

    /** kind is 'page' or 'section'; list is [{id, label}], where a null id means the top. */
    function setMarkers(kind, list, carried) {
        markers[kind] = { list: list || [], carried: carried || '' };
        report();
    }

    function markerLabel(set) {
        var label = set.carried;
        for (var i = 0; i < set.list.length; i++) {
            var page = 0;
            if (set.list[i].id) {
                var el = document.getElementById(set.list[i].id);
                if (!el) continue;
                page = pageOfElement(el);
            }
            if (page <= state.page) label = set.list[i].label;
            else break;
        }
        return label;
    }

    /** The contents section on screen now, e.g. for naming a new note. */
    function currentSection() {
        return markerLabel(markers.section);
    }

    function progression() {
        return state.count > 1 ? state.page / state.count : 0;
    }

    function goToProgression(p) {
        measure();
        var page = p >= 1 ? state.count - 1 : Math.floor(p * state.count);
        show(page);
    }

    function pageOfElement(el) {
        var rect = el.getBoundingClientRect();
        var left = rect.left + scroller().scrollLeft;
        return Math.floor(left / pageWidth());
    }

    function goToId(id) {
        var el = document.getElementById(id);
        if (!el) {
            var named = document.getElementsByName(id);
            el = named.length ? named[0] : null;
        }
        if (el) show(pageOfElement(el));
    }

    function next() {
        if (state.page < state.count - 1) show(state.page + 1);
        else if (bridge) bridge.nextChapter();
    }

    function prev() {
        if (state.page > 0) show(state.page - 1);
        else if (bridge) bridge.previousChapter();
    }

    /** Applies reader settings; values are CSS strings chosen by the app. */
    function applyStyle(style) {
        var keys = Object.keys(style);
        for (var i = 0; i < keys.length; i++) {
            if (keys[i] === 'theme') {
                if (style.theme) root.setAttribute('data-arch-theme', style.theme);
                else root.removeAttribute('data-arch-theme');
            } else {
                root.style.setProperty('--arch-' + keys[i], style[keys[i]]);
            }
        }
    }

    function setStyle(style) {
        applyStyle(style);
        relayout();
    }

    // Settings the app put in the page head, applied before the first layout.
    if (window.ARCHEION_STYLE) applyStyle(window.ARCHEION_STYLE);

    function relayout() {
        var p = progression();
        // Let the new layout settle before measuring.
        window.requestAnimationFrame(function () { goToProgression(p); });
    }

    function initialPosition() {
        var params = new URLSearchParams(window.location.search);
        if (window.location.hash.length > 1) {
            goToId(decodeURIComponent(window.location.hash.substring(1)));
        } else {
            goToProgression(parseFloat(params.get('p') || '0') || 0);
        }
    }

    // --- Highlights -------------------------------------------------------------------
    // A highlight is [start, end) in characters over the body's text nodes, in document
    // order. Wrapping text in <mark> splits nodes but keeps that text, so offsets stay valid.

    var XHTML_NS = 'http://www.w3.org/1999/xhtml';

    function textWalker() {
        return document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null, false);
    }

    function absoluteOffset(container, offset) {
        var range = document.createRange();
        range.setStart(document.body, 0);
        range.setEnd(container, offset);
        return range.toString().length;
    }

    function rangeFromOffsets(start, end) {
        var walker = textWalker();
        var pos = 0;
        var range = document.createRange();
        var startSet = false;
        var node;
        while ((node = walker.nextNode())) {
            var len = node.data.length;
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

    function wrapRange(range, id, withNote) {
        var nodes = [];
        var walker = textWalker();
        var node;
        while ((node = walker.nextNode())) {
            if (range.intersectsNode(node)) nodes.push(node);
        }
        for (var i = 0; i < nodes.length; i++) {
            var n = nodes[i];
            var s = n === range.startContainer ? range.startOffset : 0;
            var e = n === range.endContainer ? range.endOffset : n.data.length;
            if (s >= e) continue;
            var target = n;
            if (e < target.data.length) target.splitText(e);
            if (s > 0) target = target.splitText(s);
            var mark = document.createElementNS(XHTML_NS, 'mark');
            mark.setAttribute('class', withNote ? 'arch-hl arch-note' : 'arch-hl');
            mark.setAttribute('data-arch-hl', String(id));
            target.parentNode.insertBefore(mark, target);
            mark.appendChild(target);
        }
    }

    /** Adds highlights given as [{id, start, end, note}]; note marks highlights that have one. */
    function addHighlights(list) {
        for (var i = 0; i < list.length; i++) {
            var range = rangeFromOffsets(list[i].start, list[i].end);
            if (range) wrapRange(range, list[i].id, !!list[i].note);
        }
    }

    /** Replaces every mark in the chapter with [list]. */
    function setHighlights(list) {
        var marks = document.querySelectorAll('mark.arch-hl');
        var ids = {};
        for (var i = 0; i < marks.length; i++) ids[marks[i].getAttribute('data-arch-hl')] = true;
        var keys = Object.keys(ids);
        for (var k = 0; k < keys.length; k++) removeHighlight(keys[k]);
        addHighlights(list);
    }

    function setNoteMark(id, hasNote) {
        var marks = document.querySelectorAll('mark.arch-hl[data-arch-hl="' + id + '"]');
        for (var i = 0; i < marks.length; i++) {
            marks[i].setAttribute('class', hasNote ? 'arch-hl arch-note' : 'arch-hl');
        }
    }

    function removeHighlight(id) {
        var marks = document.querySelectorAll('mark.arch-hl[data-arch-hl="' + id + '"]');
        for (var i = 0; i < marks.length; i++) {
            var mark = marks[i];
            var parent = mark.parentNode;
            while (mark.firstChild) parent.insertBefore(mark.firstChild, mark);
            parent.removeChild(mark);
            parent.normalize();
        }
    }

    /** The current selection as {start, end, text, progression}, or null. */
    function selectionInfo() {
        var selection = window.getSelection();
        if (!selection || selection.isCollapsed || !selection.rangeCount) return null;
        var range = selection.getRangeAt(0);
        if (!document.body.contains(range.commonAncestorContainer)) return null;
        var text = range.toString();
        if (!text.trim()) return null;
        return {
            start: absoluteOffset(range.startContainer, range.startOffset),
            end: absoluteOffset(range.endContainer, range.endOffset),
            text: text,
            progression: progression()
        };
    }

    function goToHighlight(id) {
        var mark = document.querySelector('mark.arch-hl[data-arch-hl="' + id + '"]');
        if (mark) show(pageOfElement(mark));
    }

    function clearSelection() {
        var selection = window.getSelection();
        if (selection) selection.removeAllRanges();
    }

    var selectionTimer = null;
    var hadSelection = false;
    document.addEventListener('selectionchange', function () {
        clearTimeout(selectionTimer);
        selectionTimer = setTimeout(function () {
            var selection = window.getSelection();
            var has = !!selection && !selection.isCollapsed;
            if (has !== hadSelection && bridge) bridge.onSelectionChanged(has);
            hadSelection = has;
        }, 150);
    });

    // Taps: left third back, right third forward.
    document.addEventListener('click', function (e) {
        if (e.defaultPrevented) return;
        var target = e.target;
        if (target && target.closest && target.closest('a[href]')) return;
        var mark = target && target.closest ? target.closest('mark.arch-hl') : null;
        if (mark && bridge) {
            bridge.onHighlightTapped(parseInt(mark.getAttribute('data-arch-hl'), 10));
            return;
        }
        var selection = window.getSelection();
        if (selection && !selection.isCollapsed) return;
        var x = e.clientX / pageWidth();
        if (x < 0.3) prev();
        else if (x > 0.7) next();
    });

    var touchStart = null;
    document.addEventListener('touchstart', function (e) {
        if (e.touches.length !== 1) { touchStart = null; return; }
        touchStart = { x: e.touches[0].clientX, y: e.touches[0].clientY };
    }, { passive: true });
    document.addEventListener('touchend', function (e) {
        if (!touchStart || e.changedTouches.length !== 1) return;
        var dx = e.changedTouches[0].clientX - touchStart.x;
        var dy = e.changedTouches[0].clientY - touchStart.y;
        touchStart = null;
        if (Math.abs(dx) > 50 && Math.abs(dx) > Math.abs(dy) * 1.5) {
            var selection = window.getSelection();
            if (selection && !selection.isCollapsed) return;
            if (dx < 0) next(); else prev();
        }
    }, { passive: true });

    // Keep scrolling page-aligned (e.g. after text selection drags the view).
    window.addEventListener('scroll', function () {
        if (!state.ready) return;
        var expected = state.page * pageWidth();
        if (Math.abs(scroller().scrollLeft - expected) > 1) scroller().scrollLeft = expected;
    });

    window.addEventListener('resize', relayout);

    function start() {
        if (state.ready) return;
        measure();
        initialPosition();
        state.ready = true;
        if (bridge) bridge.onReady(state.page, state.count);
    }

    window.addEventListener('load', function () {
        var fonts = document.fonts && document.fonts.ready;
        if (fonts) fonts.then(start, start); else start();
    });

    window.archeion = {
        next: next,
        prev: prev,
        goToProgression: goToProgression,
        goToId: goToId,
        setStyle: setStyle,
        setMarkers: setMarkers,
        currentSection: currentSection,
        progression: progression,
        addHighlights: addHighlights,
        removeHighlight: removeHighlight,
        setHighlights: setHighlights,
        setNoteMark: setNoteMark,
        goToHighlight: goToHighlight,
        selectionInfo: selectionInfo,
        clearSelection: clearSelection
    };
})();
