package io.github.christian1297.ringspot

import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryTextTest {
    @Test
    fun onlyWholeWordsAreBold() {
        val text = "Büro aktiv → Bü"
        assertEquals(listOf(13 until 15), boldRanges(text, listOf("Bü")))
        assertEquals(listOf(0 until 4), boldRanges(text, listOf("Büro")))
    }

    @Test
    fun namesWithPunctuationAndRepeatsAreFound() {
        val text = "Haus (alt) beendet, Haus (alt) aktiv"
        assertEquals(listOf(0 until 10, 20 until 30), boldRanges(text, listOf("Haus (alt)")))
        assertEquals(emptyList<IntRange>(), boldRanges(text, listOf(" ")))
    }
}
