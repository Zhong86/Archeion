package com.archeion.reader

import com.archeion.reader.domain.ReaderMargin
import com.archeion.reader.domain.ReaderSettings
import com.archeion.reader.domain.ReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderSettingsTest {

    @Test
    fun styleJsonForDarkTheme() {
        val json = ReaderSettings(130, ReaderTheme.DARK, ReaderMargin.WIDE).toStyleJson()
        assertEquals(
            """{"font-scale":"130%","margin-x":"36px","margin-y":"40px",""" +
                """"bg":"#121212","fg":"#D0D0D0","link":"#8AB4F8","theme":"dark"}""",
            json,
        )
    }

    @Test
    fun publisherThemeClearsThemeSwitch() {
        assertTrue(ReaderSettings().toStyleJson().endsWith("\"theme\":\"\"}"))
    }
}
