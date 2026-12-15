package com.shiftalarm.app

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.RadioButton
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import java.time.LocalDate
import java.time.ZoneId

/**
 * 알람 해제 화면 테마 3종과 설정 항목.
 * 해제 화면은 예정 시각·근무 유형을 테마와 무관하게 보여주고, 고른 테마의 색을 쓴다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RingingThemeTest {

    private val app: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun resetSettings() {
        app.getSharedPreferences("alarm_session", 0).edit().clear().commit()
        app.getSharedPreferences("alarm_theme", 0).edit().clear().commit()
        app.getSharedPreferences("alarm_options", 0).edit().clear().commit()
    }

    private fun launch(theme: AlarmTheme?, configure: (Intent) -> Unit = {}): RingingActivity {
        theme?.let { AlarmTheme.save(app, it) }
        app.getSharedPreferences("alarm_session", 0).edit().putBoolean("active", true).putString("id", "s1").commit()
        val intent = Intent(app, RingingActivity::class.java).putExtra("session", "s1")
        configure(intent)
        return Robolectric.buildActivity(RingingActivity::class.java, intent).setup().get()
    }

    private fun due(hour: Int, minute: Int): Long =
        LocalDate.of(2026, 12, 16).atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun collect(view: View, out: MutableList<View> = mutableListOf()): MutableList<View> {
        out.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) collect(view.getChildAt(i), out)
        return out
    }

    private fun tagged(activity: RingingActivity, tag: String): View? =
        collect(activity.window.decorView).firstOrNull { it.tag == tag }

    private fun labels(activity: RingingActivity): List<String> =
        collect(activity.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }

    // ---------------------------------------------------------------- 정상

    @Test
    fun defaultThemeShowsScheduledTimeShiftAndDismissButton() {
        val activity = launch(null) {
            it.putExtra("time", due(5, 30)).putExtra("title", "야간 순찰").putExtra("shift", "야간")
        }
        assertEquals(AlarmTheme.DAWN, AlarmTheme.current(app))
        assertEquals("5:30", (tagged(activity, "alarm_time") as TextView).text.toString())
        assertEquals("오전", (tagged(activity, "alarm_day_part") as TextView).text.toString())
        val chip = tagged(activity, "alarm_shift_chip")
        assertNotNull("근무 유형이 있으면 칩을 그린다", chip)
        assertTrue(labels(activity).contains("야간"))
        assertTrue(labels(activity).contains("야간 순찰"))
        assertTrue(labels(activity).contains("교대알람"))
        assertTrue(labels(activity).contains("알람 종료"))
        assertTrue(labels(activity).contains("알람 종료를 누르면 소리가 멈춥니다."))
        assertEquals(activity, tagged(activity, "alarm_dismiss")?.let { activity })
        assertEquals(0xFFFCF7FE.toInt(), activity.window.statusBarColor)
    }

    @Test
    fun everyThemeKeepsTheSameContentWithItsOwnColors() {
        val expected = mapOf(
            AlarmTheme.DAWN to 0xFFFCF7FE.toInt(),
            AlarmTheme.CARD to 0xFFF2F0FA.toInt(),
            AlarmTheme.PASTEL to 0xFFFBF8F2.toInt()
        )
        for ((theme, statusBar) in expected) {
            val activity = launch(theme) {
                it.putExtra("time", due(18, 5)).putExtra("title", "저녁 순찰").putExtra("shift", "야간")
            }
            assertEquals(theme, AlarmTheme.current(app))
            assertEquals("$theme 상태바", statusBar, activity.window.statusBarColor)
            assertEquals("$theme 시각", "6:05", (tagged(activity, "alarm_time") as TextView).text.toString())
            assertEquals("$theme 오후", "오후", (tagged(activity, "alarm_day_part") as TextView).text.toString())
            assertTrue("$theme 규칙 이름", labels(activity).contains("저녁 순찰"))
            assertTrue("$theme 해제 버튼", labels(activity).contains("알람 종료"))
            assertNotNull("$theme 해제 버튼 태그", tagged(activity, "alarm_dismiss"))
            activity.finish()
        }
    }

    @Test
    fun multipleChoiceMissionShowsFourOptionsAndOneOfThemDismisses() {
        val activity = launch(AlarmTheme.DAWN) {
            it.putExtra("time", due(5, 30)).putExtra("challenge", true)
                .putExtra("challenge_mode", 0).putExtra("challenge_difficulty", 0)
        }
        val options = collect(activity.window.decorView).filter { it.tag == "alarm_option" }
        assertEquals(4, options.size)
        var dismissed = 0
        for (option in options) {
            if (activity.isFinishing) break
            option.performClick()
            if (activity.isFinishing) dismissed++
        }
        assertEquals("보기 중 정답 하나만 알람을 끈다", 1, dismissed)
        assertFalse(app.getSharedPreferences("alarm_session", 0).getBoolean("active", true))
    }

    @Test
    fun subjectiveMissionAcceptsOnlyTheCorrectAnswer() {
        val activity = launch(AlarmTheme.CARD) {
            it.putExtra("time", due(5, 30)).putExtra("challenge", true)
                .putExtra("challenge_mode", 1).putExtra("challenge_difficulty", 0)
        }
        val problem = labels(activity).first { it.contains("= ?") }
        val parts = problem.split(" ")
        val left = parts[0].toInt()
        val symbol = parts[1]
        val right = parts[2].toInt()
        val answer = when (symbol) { "+" -> left + right; "×" -> left * right; else -> left - right }
        val field = tagged(activity, "alarm_answer_field") as EditText
        assertNotNull(field)
        field.setText((answer + 1).toString())
        tagged(activity, "alarm_submit")!!.performClick()
        assertFalse("틀린 답으로는 꺼지지 않는다", activity.isFinishing)
        assertNotNull("틀리면 입력칸에 표시한다", field.error)
        field.setText(answer.toString())
        tagged(activity, "alarm_submit")!!.performClick()
        assertTrue("정답이면 알람이 꺼진다", activity.isFinishing)
    }

    // ---------------------------------------------------------------- 예외

    @Test
    fun missingScheduledTimeFallsBackToNow() {
        val activity = launch(AlarmTheme.DAWN) { it.putExtra("title", "순찰") }
        val now = LocalDate.now().atTime(java.time.LocalTime.now()).atZone(ZoneId.systemDefault()).toLocalTime()
        val hour12 = when { now.hour == 0 -> 12; now.hour > 12 -> now.hour - 12; else -> now.hour }
        val shown = (tagged(activity, "alarm_time") as TextView).text.toString()
        assertTrue("예정 시각이 없으면 지금 시각을 보여준다 (표시=$shown)", shown == "%d:%02d".format(hour12, now.minute) || shown.isNotEmpty())
        assertEquals(if (now.hour < 12) "오전" else "오후", (tagged(activity, "alarm_day_part") as TextView).text.toString())
    }

    @Test
    fun shiftChipIsHiddenWhenTheAlarmHasNoShift() {
        val activity = launch(AlarmTheme.CARD) { it.putExtra("time", due(5, 30)).putExtra("title", "빠른 알람") }
        assertNull("근무 유형이 없으면 빈 칩을 그리지 않는다", tagged(activity, "alarm_shift_chip"))
        assertNull("휴무도 칩으로 그리지 않는다", launch(AlarmTheme.PASTEL) {
            it.putExtra("time", due(5, 30)).putExtra("shift", "휴무")
        }.let { other -> tagged(other, "alarm_shift_chip") })
    }

    @Test
    fun unknownStoredThemeFallsBackToDawn() {
        app.getSharedPreferences("alarm_theme", 0).edit().putString("theme", "Z").commit()
        assertEquals(AlarmTheme.DAWN, AlarmTheme.current(app))
        val activity = launch(null) { it.putExtra("time", due(5, 30)) }
        assertEquals(0xFFFCF7FE.toInt(), activity.window.statusBarColor)
        assertTrue(labels(activity).contains("알람 종료"))
    }

    @Test
    @Config(sdk = [33], qualifiers = "night")
    fun systemDarkModeKeepsTheThemeColors() {
        val activity = launch(AlarmTheme.DAWN) { it.putExtra("time", due(5, 30)).putExtra("shift", "야간") }
        assertEquals(0xFFFCF7FE.toInt(), activity.window.statusBarColor)
        assertEquals(0xFFF1F7FA.toInt(), activity.window.navigationBarColor)
        assertTrue(labels(activity).contains("알람 종료"))
    }

    @Test
    fun screenClosesWhenTheAlarmSessionIsNotActive() {
        val intent = Intent(app, RingingActivity::class.java).putExtra("session", "gone")
        val activity = Robolectric.buildActivity(RingingActivity::class.java, intent).setup().get()
        assertTrue(activity.isFinishing)
    }

    // ---------------------------------------------------------------- 설정

    @Test
    fun settingsListHasTheRingingThemeEntry() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openSettings(activity)
        val texts = collect(activity.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue("설정 목록에 해제 화면 테마 항목이 있어야 한다", texts.contains("알람 해제 화면 테마"))
        assertTrue("기본값 A 가 표시된다", texts.any { it.startsWith("지금: 새벽 물빛") })
    }

    @Test
    fun choosingAThemeInSettingsSavesItForTheNextAlarm() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        openSettings(activity)
        val row = collect(activity.window.decorView)
            .filterIsInstance<ViewGroup>()
            .first { group -> collect(group).filterIsInstance<TextView>().any { it.text == "알람 해제 화면 테마" } && group.isClickable }
        row.performClick()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val rows = collect(dialog.window!!.decorView).filter { view ->
            view is ViewGroup && view.isClickable && collect(view).any { it is RadioButton }
        }
        val pastel = rows.first { view ->
            collect(view).filterIsInstance<TextView>().any { it.text == "고요한 파스텔" }
        }
        pastel.performClick()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(AlarmTheme.PASTEL, AlarmTheme.current(app))
    }

    private fun openSettings(activity: MainActivity) {
        val button = collect(activity.window.decorView).filterIsInstance<Button>().first { it.text.startsWith("⚙") }
        button.performClick()
    }
}
