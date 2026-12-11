package com.shiftalarm.app

import android.app.Activity
import android.app.AlertDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import android.os.Looper.getMainLooper

/**
 * Builds the real confirmation sheet on the JVM and presses "이대로 적용" with the 수완병원 PDF
 * roster. This checks the screen the user actually taps: month header, name list, duty mapping
 * and the apply callback.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ShiftImportSheetTest {

    @Test
    fun sheetShowsTheMonthAndAppliesTheChosenPersonsDuties() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val roster = roster(parseSuwanPdf())

        var applied: Map<Int, String>? = null
        var appliedName: String? = null
        var appliedYear = 0
        var appliedMonth = 0
        ShiftImportSheet(
            activity, roster, 2026, 12,
            listOf("휴무", "주간", "야간"), "김하연", "12월 수완병원 근무일정표.pdf"
        ) { year, month, shifts, name ->
            appliedYear = year
            appliedMonth = month
            applied = shifts
            appliedName = name
        }.show()

        val dialog = ShadowDialog.getLatestDialog() as? AlertDialog
        assertNotNull("확인 화면이 열려야 합니다", dialog)
        dialog!!

        shadowOf(getMainLooper()).idle()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(getMainLooper()).idle()

        assertEquals(2026, appliedYear)
        assertEquals(12, appliedMonth)
        assertEquals("김하연", appliedName)
        val shifts = applied!!
        assertEquals(20, shifts.size)
        assertEquals("주간", shifts[2])
        assertEquals("야간", shifts[4])
        assertEquals("주간", shifts[27])
        assertEquals("야간", shifts[29])
        // Days 김하연 is not on duty are left untouched instead of being written as 휴무.
        assertEquals(false, shifts.containsKey(1))
        assertEquals(false, shifts.containsKey(7))
    }

    @Test
    fun cancelChangesNothing() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val roster = roster(parseSuwanPdf())
        var applied = false
        ShiftImportSheet(activity, roster, 2026, 12, listOf("휴무", "주간", "야간"), null, null) { _, _, _, _ ->
            applied = true
        }.show()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        shadowOf(getMainLooper()).idle()
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        shadowOf(getMainLooper()).idle()
        assertEquals(false, applied)
    }

    private fun roster(page: ShiftRosterParser.Page) = ShiftRosterParser.parse(page, 2026, 12)

    private fun parseSuwanPdf(): ShiftRosterParser.Page {
        val glyphs = javaClass.classLoader!!.getResourceAsStream("suwan_2026_12_glyphs.tsv")!!
            .bufferedReader().readLines()
            .filterNot { it.startsWith("#") }
            .mapNotNull { line ->
                val f = line.split("\t")
                if (f.size < 5) return@mapNotNull null
                TextBlock(f[0], f[1].toFloat(), f[2].toFloat(), f[3].toFloat(), f[4].toFloat())
            }
        return ShiftRosterParser.Page(ShiftTextLayout.words(glyphs, 841.92f, 595.32f), 841.92f, 595.32f)
    }
}
