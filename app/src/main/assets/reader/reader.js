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
        if (bridge && state.ready) bridge.onPageChanged(state.page, state.count);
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

    // Taps: left third back, right third forward, middle toggles the app's controls.
    document.addEventListener('click', function (e) {
        if (e.defaultPrevented) return;
        var target = e.target;
        if (target && target.closest && target.closest('a[href]')) return;
        var selection = window.getSelection();
        if (selection && !selection.isCollapsed) return;
        var x = e.clientX / pageWidth();
        if (x < 0.3) prev();
        else if (x > 0.7) next();
        else if (bridge) bridge.toggleControls();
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
        progression: progression
    };
})();
