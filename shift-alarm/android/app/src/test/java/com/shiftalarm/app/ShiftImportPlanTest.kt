package com.shiftalarm.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShiftImportPlanTest {

    @Test
    fun dutyWordsAreMappedToTheFourShiftTypes() {
        assertEquals("휴무", ShiftLabels.canonical("오프"))
        assertEquals("휴무", ShiftLabels.canonical("비"))
        assertEquals("휴무", ShiftLabels.canonical("OFF"))
        assertEquals("주간", ShiftLabels.canonical("데이"))
        assertEquals("주간", ShiftLabels.canonical("D"))
        assertEquals("야간", ShiftLabels.canonical("나이트"))
        assertEquals("야간", ShiftLabels.canonical("N"))
        assertEquals("이브닝", ShiftLabels.canonical("이브닝"))
        assertEquals("이브닝", ShiftLabels.canonical("E"))
        assertNull(ShiftLabels.canonical("개천절"))
        assertNull(ShiftLabels.canonical("전주여행"))
    }

    @Test
    fun namesAndDutyCodesAreToldApart() {
        assertTrue(ShiftLabels.looksLikeName("김하연"))
        assertTrue(ShiftLabels.looksLikeName("배재용"))
        assertFalse(ShiftLabels.looksLikeName("주"))
        assertFalse(ShiftLabels.looksLikeName("나이트"))
        assertFalse(ShiftLabels.looksLikeName("12"))
        assertFalse(ShiftLabels.looksLikeName("2026년10월"))
    }

    @Test
    fun unrecognizedWordIsSkippedInsteadOfGuessed() {
        val roster = rosterOf(mapOf(1 to listOf("오프"), 2 to listOf("개천절"), 3 to listOf("나이트")))
        val subject = ShiftImportPlan.subjects(roster).first()
        val raw = ShiftImportPlan.assignments(roster, subject)
        val mapping = ShiftImportPlan.defaultMapping(ShiftImportPlan.labels(raw))
        assertNull(mapping["개천절"])
        val resolved = ShiftImportPlan.resolve(raw, mapping)
        assertEquals(mapOf(1 to "휴무", 3 to "야간"), resolved)
    }

    @Test
    fun userMappingAddsTheDaysTheFileDidNotNameClearly() {
        val roster = rosterOf(mapOf(1 to listOf("오프"), 2 to listOf("개천절")))
        val subject = ShiftImportPlan.subjects(roster).first()
        val raw = ShiftImportPlan.assignments(roster, subject)
        val mapping = ShiftImportPlan.defaultMapping(ShiftImportPlan.labels(raw)).toMutableMap()
        assertEquals(mapOf(1 to "휴무"), ShiftImportPlan.resolve(raw, mapping))
        mapping["개천절"] = "휴무"
        assertEquals(mapOf(1 to "휴무", 2 to "휴무"), ShiftImportPlan.resolve(raw, mapping))
        mapping["개천절"] = null
        assertEquals(mapOf(1 to "휴무"), ShiftImportPlan.resolve(raw, mapping))
    }

    @Test
    fun teamCalendarUsesTheNameLineOrder() {
        val roster = ShiftRosterParser.Roster(
            2026, 12, ShiftRosterParser.Kind.CALENDAR,
            mapOf(
                1 to listOf("배재용", "이기훈"),
                2 to listOf("김하연", "배재용")
            ),
            listOf("주간", "야간"), emptyList(), emptyList()
        )
        val subjects = ShiftImportPlan.subjects(roster)
        assertEquals(listOf("배재용", "이기훈", "김하연"), subjects.map { it.key })
        val kim = subjects.first { it.key == "김하연" }
        assertEquals(mapOf(2 to "주간"), ShiftImportPlan.assignments(roster, kim))
        val lee = subjects.first { it.key == "이기훈" }
        assertEquals(mapOf(1 to "야간"), ShiftImportPlan.assignments(roster, lee))
    }

    @Test
    fun tablePersonOnlyGetsTheirOwnDays() {
        val roster = ShiftRosterParser.Roster(
            2026, 11, ShiftRosterParser.Kind.TABLE, emptyMap(), emptyList(),
            listOf(
                ShiftRosterParser.Person("김하연", mapOf(1 to listOf("주"), 2 to listOf("야"))),
                ShiftRosterParser.Person("배재용", mapOf(1 to listOf("야")))
            ),
            emptyList()
        )
        val subjects = ShiftImportPlan.subjects(roster)
        assertEquals(listOf("김하연", "배재용"), subjects.map { it.key })
        val raw = ShiftImportPlan.assignments(roster, subjects.first())
        assertEquals(mapOf(1 to "주", 2 to "야"), raw)
        assertEquals(
            mapOf(1 to "주간", 2 to "야간"),
            ShiftImportPlan.resolve(raw, ShiftImportPlan.defaultMapping(ShiftImportPlan.labels(raw)))
        )
    }

    private fun rosterOf(days: Map<Int, List<String>>) = ShiftRosterParser.Roster(
        2026, 10, ShiftRosterParser.Kind.CALENDAR, days, emptyList(), emptyList(), emptyList()
    )
}
