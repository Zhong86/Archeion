package com.archeion.reader.domain

enum class ReaderTheme(val background: Int, val foreground: Int, val link: Int) {
    /** The book's own colours, on white. */
    ORIGINAL(0xFFFFFFFF.toInt(), 0xFF1A1A1A.toInt(), 0xFF6D28D9.toInt()),
    LIGHT(0xFFFFFFFF.toInt(), 0xFF0F172A.toInt(), 0xFF6D28D9.toInt()),
    SEPIA(0xFFF4ECD8.toInt(), 0xFF5B4636.toInt(), 0xFF8A4B08.toInt()),

    /** Violet night, matching the app's dark theme. */
    DARK(0xFF110D1C.toInt(), 0xFFE6E1F2.toInt(), 0xFFC4B5FD.toInt()),
}

enum class ReaderMargin(val horizontalPx: Int, val verticalPx: Int) {
    NARROW(10, 18),
    NORMAL(20, 28),
    WIDE(36, 40),
}

data class ReaderSettings(
    /** Percent of the book's base font size. */
    val fontScale: Int = 100,
    val theme: ReaderTheme = ReaderTheme.ORIGINAL,
    val margin: ReaderMargin = ReaderMargin.NORMAL,
) {
    /** The style object reader.js applies: CSS variable values plus the theme switch. */
    fun toStyleJson(): String {
        val entries = listOf(
            "font-scale" to "$fontScale%",
            "margin-x" to "${margin.horizontalPx}px",
            "margin-y" to "${margin.verticalPx}px",
            "bg" to css(theme.background),
            "fg" to css(theme.foreground),
            "link" to css(theme.link),
            "theme" to if (theme == ReaderTheme.ORIGINAL) "" else theme.name.lowercase(),
        )
        return entries.joinToString(",", "{", "}") { (k, v) -> "\"$k\":\"$v\"" }
    }

    companion object {
        const val MIN_FONT_SCALE = 70
        const val MAX_FONT_SCALE = 220
        const val FONT_SCALE_STEP = 10

        private fun css(color: Int) = "#%06X".format(color and 0xFFFFFF)
    }
}
