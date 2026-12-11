package com.shiftalarm.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Looper.getMainLooper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * The bug the user hit on 2026-12-12 with the 마이듀티 October capture: after "이대로 적용" the
 * month showed duties the photo never had (주간 on a day marked 오프, 휴무 on a day marked 나이트).
 *
 * The cause is that a personal calendar only writes the days it read. Every other day keeps the
 * repeat pattern (주주야야휴휴 here), so an unread cell turns into 주간/야간/휴무. These tests pin
 * both halves: which days are unread, and that the screen now says so before anything is written.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ShiftImportUnreadDaysTest {

    /** The user's own repeating pattern, anchored so the arithmetic is easy to read. */
    private fun repeatPattern(day: Int): String =
        listOf("주간", "주간", "야간", "야간", "휴무", "휴무")[(day - 1) % 6]

    @Test
    fun aFullyReadCaptureLeavesNoDayBehind() {
        val roster = parse(capture())
        val subject = ShiftImportPlan.subjects(roster).first()
        val raw = ShiftImportPlan.assignments(roster, subject)
        val mapping = ShiftImportPlan.defaultMapping(ShiftImportPlan.labels(raw))
        val resolved = ShiftImportPlan.resolve(raw, mapping)

        assertEquals(31, resolved.size)
        assertEquals(setOf("휴무", "야간"), resolved.values.toSet())
        assertTrue(ShiftImportPlan.unreadDays(raw, mapping, 2026, 10).isEmpty())
        assertTrue(ShiftImportPlan.foreignShifts(resolved, emptyMap()).isEmpty())
    }

    @Test
    fun chipsThePhoneMissedBecomeUnreadDaysAndAreNamedWithTheDutiesThatStay() {
        val dropped = setOf(6, 11, 13, 18, 22, 29)
        val roster = parse(capture(dropChips = dropped))
        val subject = ShiftImportPlan.subjects(roster).first()
        val raw = ShiftImportPlan.assignments(roster, subject)
        val mapping = ShiftImportPlan.defaultMapping(ShiftImportPlan.labels(raw))
        val resolved = ShiftImportPlan.resolve(raw, mapping)

        // The photo marks 13일 as 오프, but that cell was not read: nothing is written for it.
        assertEquals("휴무", monthDuty.getValue(13))
        assertFalse(resolved.containsKey(13))

        assertEquals(dropped.toList(), ShiftImportPlan.unreadDays(raw, mapping, 2026, 10))

        val leftovers = ShiftImportPlan.leftovers(dropped.toList()) { day -> repeatPattern(day) }
        // The two shapes the user described, straight out of the repeat pattern.
        assertEquals("휴무", monthDuty.getValue(13))
        assertEquals("주간", leftovers[13])          // "오프인데 주간이라고 적혀 있다"
        assertEquals("야간", monthDuty.getValue(11))
        assertEquals("휴무", leftovers[11])          // "나이트인데 휴무라고 적혀 있다"

        val foreign = ShiftImportPlan.foreignShifts(resolved, leftovers)
        assertEquals("a 주간 day is left over although the photo has no 주간", 1, foreign["주간"])
        assertFalse(foreign.containsKey("야간"))
    }

    @Test
    fun aPersonalMemoCanBecomeTheDutyWhenItsChipWasNotRead() {
        // Day 4 keeps the memo "대체휴일" (the recognizer split it into 대체 + 휴일) and its 나이트
        // chip was lost. "휴일" is a day-off word, so the day is written as 휴무 — the mapping row
        // the user saw as “휴일 → 휴무”. The mapping list now shows that this word covers 1 day.
        val page = capture()
        val blocks = page.blocks.filterNot { block ->
            (block.text == "대체휴일") || (block.text == "나이트" && block.top == 389f && block.left == 16f)
        } + TextBlock("휴일", 60f, 414f, 26f, 15f)
        val parsed = ShiftRosterParser.parse(ShiftRosterParser.Page(blocks, page.width, page.height), 2026, 12)
        val subject = ShiftImportPlan.subjects(parsed).first()
        val raw = ShiftImportPlan.assignments(parsed, subject)

        assertEquals(listOf("오프", "나이트", "휴일"), ShiftImportPlan.labels(raw))
        assertEquals("야간", monthDuty.getValue(4))
        assertEquals("휴무", ShiftImportPlan.resolve(raw, ShiftImportPlan.defaultMapping(ShiftImportPlan.labels(raw)))[4])
        assertEquals(listOf(4), ShiftImportPlan.daysByLabel(raw)["휴일"])
    }

    @Test
    fun theSheetCountsTheUnreadDaysBeforeAnythingIsWritten() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val roster = parse(capture(dropChips = setOf(6, 11, 13, 18, 22, 29)))
        var applied: Map<Int, String>? = null

        ShiftImportSheet(
            activity, roster, 2026, 10,
            listOf("휴무", "주간", "야간"), null, "마이듀티 10월.jpg",
            existingShift = { _, _, day -> repeatPattern(day) }
        ) { _, _, shifts, _ -> applied = shifts }.show()

        val sheet = ShadowDialog.getLatestDialog() as AlertDialog
        shadowOf(getMainLooper()).idle()
        val texts = allTexts(sheet)
        assertTrue(texts.toString(), texts.any { it.contains("확인 필요 6일") })
        assertTrue(texts.toString(), texts.any { it.contains("6일 · 11일 · 13일 · 18일 · 22일 · 29일") })
        assertTrue(texts.toString(), texts.any { it.contains("사진에 없던 '주간' 1일이 남아요") })
        assertTrue(texts.toString(), texts.any { it.contains("확인 필요한 날만 보기") })
        // A label row says how many days it covers, so "적용 안 함" shows what it costs.
        assertTrue(texts.toString(), texts.any { it.contains("“오프”") && it.contains("12일") })
        assertEquals(null, applied)
    }

    @Test
    fun applyingAsksOnceMoreAndKeepsTheDaysTheUserAgreedTo() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val roster = parse(capture(dropChips = setOf(6, 11, 13, 18, 22, 29)))
        var applied: Map<Int, String>? = null

        ShiftImportSheet(
            activity, roster, 2026, 10,
            listOf("휴무", "주간", "야간"), null, null,
            existingShift = { _, _, day -> repeatPattern(day) }
        ) { _, _, shifts, _ -> applied = shifts }.show()

        val sheet = ShadowDialog.getLatestDialog() as AlertDialog
        shadowOf(getMainLooper()).idle()
        sheet.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(getMainLooper()).idle()

        val confirm = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(confirm !== sheet)
        val message = allTexts(confirm).toString()
        assertTrue(message, message.contains("6일이에요"))
        assertTrue(message, message.contains("사진에 없던 '주간' 1일"))
        assertTrue(message, message.contains("휴무로 채우기"))
        assertEquals(null, applied)

        confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(getMainLooper()).idle()
        val shifts = applied ?: throw AssertionError("근무가 적용되지 않았어요")
        assertEquals(25, shifts.size)
        assertEquals(setOf("휴무", "야간"), shifts.values.toSet())
        for (day in listOf(6, 11, 13, 18, 22, 29)) assertFalse(shifts.containsKey(day))
        assertEquals("야간", shifts[4])
    }

    @Test
    fun fillingTheUnreadDaysWithTheDayOffCoversTheWholeMonth() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val roster = parse(capture(dropChips = setOf(6, 11, 13, 18, 22, 29)))
        var applied: Map<Int, String>? = null

        ShiftImportSheet(
            activity, roster, 2026, 10,
            listOf("휴무", "주간", "야간"), null, null,
            existingShift = { _, _, day -> repeatPattern(day) }
        ) { _, _, shifts, _ -> applied = shifts }.show()

        val sheet = ShadowDialog.getLatestDialog() as AlertDialog
        shadowOf(getMainLooper()).idle()
        sheet.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(getMainLooper()).idle()

        val confirm = ShadowDialog.getLatestDialog() as AlertDialog
        confirm.getButton(AlertDialog.BUTTON_NEUTRAL).performClick()
        shadowOf(getMainLooper()).idle()

        val shifts = applied ?: throw AssertionError("근무가 적용되지 않았어요")
        assertEquals(31, shifts.size)
        for (day in listOf(6, 11, 13, 18, 22, 29)) assertEquals("휴무", shifts[day])
        assertEquals("야간", shifts[4])
        assertFalse(shifts.containsValue("주간"))
    }

    @Test
    fun aFullyReadPersonalCalendarAppliesWithoutAnExtraQuestion() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val roster = parse(capture())
        var applied: Map<Int, String>? = null

        ShiftImportSheet(
            activity, roster, 2026, 10,
            listOf("휴무", "주간", "야간"), null, null,
            existingShift = { _, _, day -> repeatPattern(day) }
        ) { _, _, shifts, _ -> applied = shifts }.show()

        val sheet = ShadowDialog.getLatestDialog() as AlertDialog
        shadowOf(getMainLooper()).idle()
        sheet.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(getMainLooper()).idle()

        val shifts = applied ?: throw AssertionError("근무가 적용되지 않았어요")
        assertEquals(31, shifts.size)
        assertEquals(monthDuty, shifts)
    }

    // ---------------------------------------------------------------- helpers

    private val monthDuty = mapOf(
        1 to "휴무", 2 to "휴무", 3 to "야간", 4 to "야간", 5 to "휴무",
        6 to "휴무", 7 to "휴무", 8 to "휴무", 9 to "야간", 10 to "야간",
        11 to "야간", 12 to "휴무", 13 to "휴무", 14 to "야간", 15 to "야간",
        16 to "휴무", 17 to "휴무", 18 to "야간", 19 to "야간", 20 to "야간",
        21 to "휴무", 22 to "휴무", 23 to "휴무", 24 to "휴무", 25 to "야간",
        26 to "야간", 27 to "휴무", 28 to "야간", 29 to "야간", 30 to "야간", 31 to "야간"
    )

    private fun parse(page: ShiftRosterParser.Page) = ShiftRosterParser.parse(page, 2026, 12)

    private fun allTexts(dialog: AlertDialog): List<String> {
        val root = dialog.window?.decorView ?: return emptyList()
        val out = mutableListOf<String>()
        fun walk(view: View) {
            val value = (view as? TextView)?.text?.toString()
            if (!value.isNullOrBlank()) out.add(value)
            if (view is ViewGroup) for (index in 0 until view.childCount) walk(view.getChildAt(index))
        }
        walk(root)
        return out
    }

    /** The 마이듀티 capture fixture, optionally without the duty chips of some days. */
    private fun capture(dropChips: Set<Int> = emptySet()): ShiftRosterParser.Page {
        val lines = javaClass.classLoader!!.getResourceAsStream("my_duty_2026_10_ocr.tsv")!!
            .bufferedReader().readLines()
        var width = 0f
        var height = 0f
        val blocks = mutableListOf<TextBlock>()
        for (line in lines) {
            if (line.startsWith("#")) {
                val parts = line.removePrefix("#").trim().split("\t")
                if (parts.firstOrNull() == "size") { width = parts[1].toFloat(); height = parts[2].toFloat() }
                continue
            }
            val f = line.split("\t")
            if (f.size < 5) continue
            blocks.add(TextBlock(f[0], f[1].toFloat(), f[2].toFloat(), f[3].toFloat(), f[4].toFloat()))
        }
        if (dropChips.isEmpty()) return ShiftRosterParser.Page(blocks, width, height)
        val chips = blocks.filter { it.width == 44f && it.height == 16f && it.text != "이브닝" }
        val numbers = blocks.filter { it.width == 22f && it.height == 16f }
        val removed = chips.filter { chip ->
            val day = numbers.minByOrNull { number ->
                val dx = kotlin.math.abs(number.left + number.width / 2f - (chip.left + chip.width / 2f))
                val dy = kotlin.math.abs(number.top + number.height / 2f - (chip.top + chip.height / 2f - 59f))
                dx + dy
            }?.text?.toIntOrNull()
            day in dropChips
        }
        return ShiftRosterParser.Page(blocks - removed.toSet(), width, height)
    }
}
