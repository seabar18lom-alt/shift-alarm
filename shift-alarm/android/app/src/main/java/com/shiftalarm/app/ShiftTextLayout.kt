package com.shiftalarm.app

import kotlin.math.abs
import kotlin.math.max

/**
 * Rebuilds readable words from the pieces of text a PDF or an OCR engine gives back.
 *
 * Both sources break text into small fragments: a PDF can report one glyph per character and an
 * OCR engine can split a word into syllables. Grouping them back into words with a bounding box
 * each is what lets the roster parser treat every source the same way.
 */
object ShiftTextLayout {

    /**
     * Clusters glyphs into lines and joins neighbouring glyphs into words.
     *
     * [pageWidth]/[pageHeight] are only used to scale the gaps, so the same thresholds work for a
     * 842pt PDF page and a 1080px photo.
     */
    fun words(glyphs: List<TextBlock>, pageWidth: Float, pageHeight: Float): List<TextBlock> {
        if (glyphs.isEmpty() || pageWidth <= 0f || pageHeight <= 0f) return emptyList()
        val sorted = glyphs.sortedWith(compareBy({ it.top }, { it.left }))
        val lines = mutableListOf<MutableList<TextBlock>>()
        for (glyph in sorted) {
            val line = lines.lastOrNull()
            val reference = line?.firstOrNull()
            val tolerance = max(pageHeight * 0.004f, (reference?.height ?: glyph.height) * 0.55f)
            if (line != null && reference != null && abs(reference.top - glyph.top) <= tolerance) {
                line.add(glyph)
            } else {
                lines.add(mutableListOf(glyph))
            }
        }
        val gapLimit = pageWidth * 0.0085f
        val out = mutableListOf<TextBlock>()
        for (line in lines) {
            var text = StringBuilder()
            var left = 0f
            var right = 0f
            var top = 0f
            var height = 0f
            fun flush() {
                if (text.isNotEmpty()) {
                    out.add(TextBlock(text.toString(), left, top, (right - left).coerceAtLeast(0.01f), height.coerceAtLeast(0.01f)))
                    text = StringBuilder()
                }
            }
            for (glyph in line.sortedBy { it.left }) {
                if (text.isNotEmpty()) {
                    val gap = glyph.left - right
                    val limit = max(gapLimit, glyph.height * 0.9f)
                    if (gap > limit) flush()
                }
                if (text.isEmpty()) {
                    left = glyph.left
                    top = glyph.top
                    height = glyph.height
                }
                text.append(glyph.text)
                right = max(right, glyph.left + glyph.width)
                height = max(height, glyph.height)
            }
            flush()
        }
        return out
    }

    /**
     * Joins single characters that an OCR engine reported separately back into one word.
     * Elements that are far apart (real table cells) stay separate.
     */
    fun joinCharacterFragments(blocks: List<TextBlock>): List<TextBlock> {
        if (blocks.size < 2) return blocks
        val out = mutableListOf<TextBlock>()
        val fragment = mutableListOf<Boolean>()
        for (block in blocks.sortedWith(compareBy({ it.top }, { it.left }))) {
            val previous = out.lastOrNull()
            val previousIsFragment = fragment.lastOrNull() == true
            val sameLine = previous != null && abs(previous.top - block.top) <= block.height * 0.6f
            val gap = if (previous == null) Float.MAX_VALUE else block.left - (previous.left + previous.width)
            if (previous != null && previousIsFragment && block.text.length == 1 && sameLine &&
                gap in -block.height * 0.2f..block.height * 0.35f
            ) {
                out[out.lastIndex] = TextBlock(
                    previous.text + block.text,
                    previous.left,
                    previous.top,
                    (block.left + block.width - previous.left).coerceAtLeast(previous.width),
                    max(previous.height, block.height)
                )
                fragment[fragment.lastIndex] = true
            } else {
                out.add(block)
                fragment.add(block.text.length == 1)
            }
        }
        return out
    }
}
