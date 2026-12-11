package com.shiftalarm.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real-world fixtures:
 *  - my_duty_2026_10_ocr.tsv: word boxes an OCR engine returns for the 마이듀티 calendar capture
 *    (attachments/2026-12-12/1000011375-…jpg). Positions were measured from the actual screenshot.
 *  - suwan_2026_12_glyphs.tsv: glyph boxes extracted from the real 수완병원 PDF with PDFBox.
 */
class ShiftRosterParserTest {

    private fun imageFixture(name: String): ShiftRosterParser.Page {
        val lines = resource(name)
        var width = 0f
        var height = 0f
        val blocks = mutableListOf<TextBlock>()
        for (line in lines) {
            if (line.startsWith("#")) {
                val parts = line.removePrefix("#").trim().split("\t")
                if (parts.firstOrNull() == "size") {
                    width = parts[1].toFloat()
                    height = parts[2].toFloat()
                }
                continue
            }
            val f = line.split("\t")
            if (f.size < 5) continue
            blocks.add(TextBlock(f[0], f[1].toFloat(), f[2].toFloat(), f[3].toFloat(), f[4].toFloat()))
        }
        return ShiftRosterParser.Page(blocks, width, height)
    }

    private fun glyphFixture(name: String, width: Float, height: Float): ShiftRosterParser.Page {
        val glyphs = resource(name).filterNot { it.startsWith("#") }.mapNotNull { line ->
            val f = line.split("\t")
            if (f.size < 5) return@mapNotNull null
            TextBlock(f[0], f[1].toFloat(), f[2].toFloat(), f[3].toFloat(), f[4].toFloat())
        }
        return ShiftRosterParser.Page(ShiftTextLayout.words(glyphs, width, height), width, height)
    }

    private fun resource(name: String): List<String> =
        javaClass.classLoader!!.getResourceAsStream(name)!!.bufferedReader().readLines()

    private val monthDuty = mapOf(
        1 to "휴무", 2 to "휴무", 3 to "야간", 4 to "야간", 5 to "휴무",
        6 to "휴무", 7 to "휴무", 8 to "휴무", 9 to "야간", 10 to "야간",
        11 to "야간", 12 to "휴무", 13 to "휴무", 14 to "야간", 15 to "야간",
        16 to "휴무", 17 to "휴무", 18 to "야간", 19 to "야간", 20 to "야간",
        21 to "휴무", 22 to "휴무", 23 to "휴무", 24 to "휴무", 25 to "야간",
        26 to "야간", 27 to "휴무", 28 to "야간", 29 to "야간", 30 to "야간", 31 to "야간"
    )

    @Test
    fun calendarScreenshotKeepsEveryDayAndIgnoresThePreviousMonth() {
        val roster = ShiftRosterParser.parse(imageFixture("my_duty_2026_10_ocr.tsv"), 2026, 12)
        assertEquals(2026, roster.year)
        assertEquals(10, roster.month)
        assertEquals(ShiftRosterParser.Kind.CALENDAR, roster.kind)
        assertEquals(31, roster.days.keys.size)
        assertEquals("오프", roster.days[1]?.first())
        assertEquals("나이트", roster.days[3]?.first())
        assertTrue(roster.days[24]!!.contains("오프"))
        // The faded 9월 27~30 cells at the top of the capture are not October.
        assertFalse(roster.days.keys.any { it < 1 })
        assertFalse(roster.days.values.flatten().contains("이브닝"))
        // Personal memos stay next to the duty but are never mistaken for it.
        assertTrue(roster.days[1]!!.contains("국군의날"))
        assertEquals(
            monthDuty.mapValues { it.value }.keys,
            roster.days.keys
        )
    }

    @Test
    fun calendarScreenshotBecomesDutyForEveryDay() {
        val roster = ShiftRosterParser.parse(imageFixture("my_duty_2026_10_ocr.tsv"), 2026, 12)
        val subjects = ShiftImportPlan.subjects(roster)
        assertEquals(listOf(ShiftImportPlan.SINGLE), subjects.map { it.key })
        val raw = ShiftImportPlan.assignments(roster, subjects.first())
        assertEquals(31, raw.size)
        val resolved = ShiftImportPlan.resolve(raw, ShiftImportPlan.defaultMapping(ShiftImportPlan.labels(raw)))
        assertEquals(monthDuty, resolved)
        assertEquals(15, resolved.values.count { it == "휴무" })
        assertEquals(16, resolved.values.count { it == "야간" })
    }

    @Test
    fun suwanPdfIsReadAsATeamCalendar() {
        val page = glyphFixture("suwan_2026_12_glyphs.tsv", 841.92f, 595.32f)
        val roster = ShiftRosterParser.parse(page, 2020, 1)
        assertEquals(2026, roster.year)
        assertEquals(12, roster.month)
        assertEquals(ShiftRosterParser.Kind.CALENDAR, roster.kind)
        assertEquals(listOf("주간", "야간"), roster.roles)
        assertEquals(31, roster.days.keys.size)
        val names = ShiftImportPlan.subjects(roster).map { it.key }
        assertTrue(names.containsAll(listOf("김하연", "배재용", "이기훈")))
    }

    @Test
    fun suwanPdfGivesKimHayeonHerOwnDuties() {
        val roster = ShiftRosterParser.parse(glyphFixture("suwan_2026_12_glyphs.tsv", 841.92f, 595.32f), 2020, 1)
        val subject = ShiftImportPlan.subjects(roster).first { it.key == "김하연" }
        val raw = ShiftImportPlan.assignments(roster, subject)
        assertEquals(20, raw.size)
        assertEquals("주간", raw[2])
        assertEquals("야간", raw[4])
        assertEquals("주간", raw[8])
        assertEquals("야간", raw[10])
        assertEquals("주간", raw[27])
        assertEquals("야간", raw[29])
        // Dec 7 is printed as "4" in the source PDF; the grid position wins.
        assertFalse(raw.containsKey(7))
        assertTrue(roster.notes.any { it.contains("7일") })
    }

    @Test
    fun wideTableWithCodesIsReadPerPerson() {
        val blocks = mutableListOf<TextBlock>()
        blocks.add(TextBlock("2026년 11월", 10f, 8f, 120f, 18f))
        blocks.add(TextBlock("이름", 10f, 40f, 30f, 14f))
        for (day in 1..14) blocks.add(TextBlock(day.toString(), 120f + (day - 1) * 40f, 40f, 18f, 14f))
        val codes = listOf("주", "야", "비", "휴")
        val peopleRow = mapOf("김하연" to 60f, "배재용" to 86f, "이기훈" to 112f)
        var index = 0
        for ((name, y) in peopleRow) {
            blocks.add(TextBlock(name, 10f, y - 7f, 40f, 14f))
            for (day in 1..14) {
                val code = codes[(day + index) % codes.size]
                blocks.add(TextBlock(code, 128f + (day - 1) * 40f, y - 7f, 10f, 14f))
            }
            index++
        }
        val roster = ShiftRosterParser.parse(ShiftRosterParser.Page(blocks, 800f, 200f), 2026, 1)
        assertEquals(ShiftRosterParser.Kind.TABLE, roster.kind)
        assertEquals(2026, roster.year)
        assertEquals(11, roster.month)
        assertEquals(listOf("김하연", "배재용", "이기훈"), roster.people.map { it.name })
        val kim = ShiftImportPlan.subjects(roster).first { it.key == "김하연" }
        val raw = ShiftImportPlan.assignments(roster, kim)
        assertEquals(14, raw.size)
        assertEquals("야", raw[1])
        assertEquals("비", raw[2])
        assertEquals("휴", raw[3])
        assertEquals("주", raw[4])
        val resolved = ShiftImportPlan.resolve(raw, ShiftImportPlan.defaultMapping(ShiftImportPlan.labels(raw)))
        assertEquals("야간", resolved[1])
        assertEquals("휴무", resolved[2])
        assertEquals("휴무", resolved[3])
        assertEquals("주간", resolved[4])
        assertEquals("야간", resolved[13])
    }

    @Test
    fun calendarStartingOnMondayStillGetsTheRightDates() {
        // 2026-10-01 is a Thursday; this grid starts its weeks on Monday.
        val blocks = calendarGrid(2026, 10, firstWeekdayOffset = 1)
        val roster = ShiftRosterParser.parse(ShiftRosterParser.Page(blocks, 600f, 400f), 1999, 1)
        assertEquals(2026, roster.year)
        assertEquals(10, roster.month)
        assertEquals(31, roster.days.keys.size)
        val subject = ShiftImportPlan.subjects(roster).first()
        val raw = ShiftImportPlan.assignments(roster, subject)
        assertEquals(31, raw.size)
        val resolved = ShiftImportPlan.resolve(raw, ShiftImportPlan.defaultMapping(ShiftImportPlan.labels(raw)))
        assertEquals(31, resolved.size)
        assertEquals("주간", resolved[1])
        assertEquals("주간", resolved[29])
    }

    @Test
    fun aMissedWeekIsShiftedBackIntoPlace() {
        val blocks = calendarGrid(2026, 10, firstWeekdayOffset = 0, skipWeek = 3)
        val roster = ShiftRosterParser.parse(ShiftRosterParser.Page(blocks, 600f, 400f), 1999, 1)
        val subject = ShiftImportPlan.subjects(roster).first()
        val raw = ShiftImportPlan.assignments(roster, subject)
        // Days 18..24 were not visible in the picture at all.
        assertFalse(raw.keys.any { it in 18..24 })
        assertEquals(24, raw.size)
        assertTrue(roster.notes.any { it.contains("주") })
    }

    /** Builds a 7-column month grid the way a roster app draws it. */
    private fun calendarGrid(
        year: Int,
        month: Int,
        firstWeekdayOffset: Int,
        skipWeek: Int? = null
    ): List<TextBlock> {
        val blocks = mutableListOf<TextBlock>()
        blocks.add(TextBlock("${year}년 ${month}월", 20f, 10f, 140f, 20f))
        val names = listOf("일", "월", "화", "수", "목", "금", "토")
        for (col in 0..6) {
            blocks.add(TextBlock(names[(col + firstWeekdayOffset) % 7], 100f + col * 70f, 40f, 18f, 14f))
        }
        val monthDays = java.time.YearMonth.of(year, month).lengthOfMonth()
        var week = 0
        for (day in 1..monthDays) {
            val dow = java.time.LocalDate.of(year, month, day).dayOfWeek.value % 7
            val col = Math.floorMod(dow - firstWeekdayOffset, 7)
            if (col == 0 && day != 1) week++
            if (week == skipWeek) continue
            val y = 70f + week * 60f
            blocks.add(TextBlock(day.toString(), 100f + col * 70f, y, 18f, 14f))
            blocks.add(TextBlock(if (day % 2 == 1) "데이" else "나이트", 100f + col * 70f, y + 22f, 40f, 14f))
        }
        return blocks
    }

    @Test
    fun unknownPageIsReportedInsteadOfGuessed() {
        val blocks = listOf(
            TextBlock("회의록", 10f, 10f, 60f, 20f),
            TextBlock("오늘의 날씨는 맑음", 10f, 40f, 200f, 20f)
        )
        val roster = ShiftRosterParser.parse(ShiftRosterParser.Page(blocks, 400f, 300f), 2026, 12)
        assertTrue(roster.isEmpty)
        assertEquals(ShiftRosterParser.Kind.UNKNOWN, roster.kind)
        assertTrue(roster.notes.isNotEmpty())
    }

    @Test
    fun monthIsFoundInManyFormats() {
        val cases = mapOf(
            "2026년 10월 근무표" to (2026 to 10),
            "2026. 11 근무일정" to (2026 to 11),
            "12월 수완병원 근무 일정 2026" to (2026 to 12),
            "2027/3 duty" to (2027 to 3)
        )
        for ((title, expected) in cases) {
            val blocks = mutableListOf(TextBlock(title, 10f, 10f, 300f, 20f))
            for (day in 1..28) {
                blocks.add(TextBlock(day.toString(), 20f + (day % 7) * 50f, 60f + (day / 7) * 40f, 18f, 14f))
                blocks.add(TextBlock(if (day % 2 == 0) "주" else "야", 20f + (day % 7) * 50f, 75f + (day / 7) * 40f, 14f, 12f))
            }
            val roster = ShiftRosterParser.parse(ShiftRosterParser.Page(blocks, 400f, 300f), 1999, 1)
            assertEquals("title=$title", expected, roster.year to roster.month)
        }
    }
}
