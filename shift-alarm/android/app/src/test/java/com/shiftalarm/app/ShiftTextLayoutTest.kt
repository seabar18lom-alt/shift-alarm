package com.shiftalarm.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ShiftTextLayoutTest {

    private fun glyph(text: String, left: Float, top: Float, width: Float = 10f, height: Float = 10f) =
        TextBlock(text, left, top, width, height)

    @Test
    fun glyphsOfOneWordBecomeOneBlock() {
        val glyphs = listOf(
            glyph("2", 100f, 20f), glyph("0", 110f, 20f), glyph("2", 120f, 20f), glyph("6", 130f, 20f),
            glyph("년", 140f, 20f)
        )
        val words = ShiftTextLayout.words(glyphs, 842f, 595f)
        assertEquals(1, words.size)
        assertEquals("2026년", words[0].text)
        assertEquals(100f, words[0].left, 0.01f)
    }

    @Test
    fun distantWordsStayApart() {
        val glyphs = listOf(
            glyph("배", 100f, 20f), glyph("재", 110f, 20f), glyph("용", 120f, 20f),
            glyph("김", 200f, 20f), glyph("하", 210f, 20f), glyph("연", 220f, 20f)
        )
        val words = ShiftTextLayout.words(glyphs, 842f, 595f)
        assertEquals(listOf("배재용", "김하연"), words.map { it.text })
    }

    @Test
    fun separateLinesStaySeparate() {
        val glyphs = listOf(
            glyph("오", 40f, 20f), glyph("프", 50f, 20f),
            glyph("나", 42f, 38f), glyph("이", 52f, 38f), glyph("트", 62f, 38f)
        )
        val words = ShiftTextLayout.words(glyphs, 842f, 595f)
        assertEquals(listOf("오프", "나이트"), words.map { it.text })
    }

    @Test
    fun splitSyllablesAreJoinedButSeparateCellsAreNot() {
        val blocks = listOf(
            TextBlock("나", 10f, 10f, 8f, 14f),
            TextBlock("이", 18f, 10f, 8f, 14f),
            TextBlock("트", 26f, 10f, 8f, 14f),
            TextBlock("주", 200f, 10f, 8f, 14f),
            TextBlock("야", 260f, 10f, 8f, 14f)
        )
        assertEquals(listOf("나이트", "주", "야"), ShiftTextLayout.joinCharacterFragments(blocks).map { it.text })
    }
}
