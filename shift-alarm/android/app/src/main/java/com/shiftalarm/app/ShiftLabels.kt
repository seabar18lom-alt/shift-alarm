package com.shiftalarm.app

/**
 * Maps the many names a shift goes by onto the four names the alarm calendar uses.
 *
 * Shift tables are written by hand or exported by other roster apps, so the same duty can be
 * "오프" in one file and "비" or "O" in another. Recognition only ever reports the word it saw;
 * this object says which of the app's shift types that word means.
 */
object ShiftLabels {
    const val OFF = "휴무"
    const val DAY = "주간"
    const val NIGHT = "야간"
    const val EVENING = "이브닝"

    /** Shift types the app knows how to name, in the order they are offered. */
    val known = listOf(DAY, EVENING, NIGHT, OFF)

    /** Default clock starts for a shift type that is created by an import. */
    fun defaultStart(shift: String): Int? = when (shift) {
        DAY -> 8 * 60
        EVENING -> 14 * 60
        NIGHT -> 20 * 60
        else -> null
    }

    private val offWords = setOf(
        "휴무", "오프", "휴", "휴일", "휴가", "비", "비번", "비번일", "쉼", "쉬는날", "주휴", "주휴일",
        "연차", "월차", "반차", "off", "offday", "offduty", "o", "休"
    )
    private val dayWords = setOf(
        "주간", "주", "주간조", "주번", "데이", "데이조", "데이번", "데이타임", "낮", "당일",
        "day", "dayshift", "d", "am", "a"
    )
    private val nightWords = setOf(
        "야간", "야", "야간조", "야번", "야간번", "나이트", "나이트조", "밤", "night", "nightshift", "n", "pm"
    )
    private val eveningWords = setOf(
        "이브닝", "이브", "이브닝조", "초", "초번", "초저녁", "저녁", "스윙", "swing", "evening", "eve", "e", "ev"
    )

    /** "오프", "OFF", "오프(휴)" … -> "휴무". Unknown words return null. */
    fun canonical(raw: String?): String? {
        val key = normalize(raw) ?: return null
        return when {
            key in offWords -> OFF
            key in dayWords -> DAY
            key in nightWords -> NIGHT
            key in eveningWords -> EVENING
            else -> null
        }
    }

    /** Lower-case letters/digits/Hangul only, so "오프(휴)" and "OFF DAY" still match. */
    fun normalize(raw: String?): String? {
        if (raw == null) return null
        val cleaned = buildString {
            for (ch in raw) {
                when {
                    ch.isLetterOrDigit() -> append(ch.lowercaseChar())
                }
            }
        }
        return cleaned.ifBlank { null }
    }

    private val namePattern = Regex("^[가-힣]{2,5}$")
    private val latinNamePattern = Regex("^[A-Za-z][A-Za-z.]{1,15}$")

    /** A word that can be a person's name in a roster (not a shift code, not a date). */
    fun looksLikeName(raw: String?): Boolean {
        val text = raw?.trim() ?: return false
        if (canonical(text) != null) return false
        if (text.any { it.isDigit() }) return false
        return namePattern.matches(text) || latinNamePattern.matches(text)
    }
}
