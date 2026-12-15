package com.shiftalarm.app

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.RadioButton
import android.widget.TextView
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.ZoneId

/**
 * 테마별 해제 화면과 설정 항목을 실제 뷰 트리로 그려 PNG 로 남긴다(에뮬레이터 없이 확인용).
 * ALARM_SCREENSHOTS=1 일 때만 실행되고, 그 외에는 건너뛴다.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w360dp-h800dp-xxhdpi")
class RingingScreenshotTest {

    private val app: Context get() = RuntimeEnvironment.getApplication()
    private val out: File get() = File(System.getProperty("alarm.screenshot.dir") ?: "build/screenshots")
    private val width = 1080
    private val height = 2400

    private fun render(view: View, name: String) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        out.mkdirs()
        FileOutputStream(File(out, name)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun collect(view: View, list: MutableList<View> = mutableListOf()): MutableList<View> {
        list.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) collect(view.getChildAt(i), list)
        return list
    }

    private fun capture(theme: AlarmTheme, name: String, missionMode: Int?) {
        AlarmTheme.save(app, theme)
        app.getSharedPreferences("alarm_session", 0).edit().putBoolean("active", true).putString("id", "shot").commit()
        val due = LocalDate.of(2026, 12, 16).atTime(5, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = Intent(app, RingingActivity::class.java).putExtra("session", "shot")
            .putExtra("time", due).putExtra("title", "야간 순찰").putExtra("shift", "야간 근무")
        if (missionMode != null) {
            intent.putExtra("challenge", true).putExtra("challenge_difficulty", 1)
            intent.putExtra("challenge_mode", missionMode)
        }
        val activity = Robolectric.buildActivity(RingingActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        render(activity.window.decorView, name)
        activity.finish()
    }

    @Test
    fun captureThemes() {
        assumeTrue("ALARM_SCREENSHOTS=1 일 때만 스크린샷을 만든다", System.getenv("ALARM_SCREENSHOTS") == "1")
        capture(AlarmTheme.DAWN, "A-새벽물빛.png", null)
        capture(AlarmTheme.CARD, "B-떠있는카드.png", null)
        capture(AlarmTheme.PASTEL, "C-고요한파스텔.png", null)
        capture(AlarmTheme.DAWN, "A-새벽물빛-미션-4지선다.png", 0)
        capture(AlarmTheme.CARD, "B-떠있는카드-미션-4지선다.png", 0)
        capture(AlarmTheme.PASTEL, "C-고요한파스텔-미션-4지선다.png", 0)
        capture(AlarmTheme.DAWN, "A-새벽물빛-미션-주관식.png", 1)
        capture(AlarmTheme.CARD, "B-떠있는카드-미션-주관식.png", 1)
        capture(AlarmTheme.PASTEL, "C-고요한파스텔-미션-주관식.png", 1)
    }

    @Test
    fun captureSettingsEntry() {
        assumeTrue("ALARM_SCREENSHOTS=1 일 때만 스크린샷을 만든다", System.getenv("ALARM_SCREENSHOTS") == "1")
        app.getSharedPreferences("alarm_theme", 0).edit().clear().commit()
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        collect(activity.window.decorView).filterIsInstance<Button>().first { it.text.startsWith("⚙") }.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        render(activity.window.decorView, "설정-알람-해제-화면-테마-항목.png")

        val row = collect(activity.window.decorView).filterIsInstance<ViewGroup>().first { group ->
            group.isClickable && collect(group).filterIsInstance<TextView>().any { it.text == "알람 해제 화면 테마" }
        }
        row.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val dialogView = dialog.window!!.decorView
        dialogView.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST)
        )
        dialogView.layout(0, 0, dialogView.measuredWidth, dialogView.measuredHeight)
        val base = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(base)
        activity.window.decorView.draw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply { color = Color.argb(110, 0, 0, 0) })
        canvas.save()
        canvas.translate(
            ((width - dialogView.measuredWidth) / 2f),
            ((height - dialogView.measuredHeight) / 2f)
        )
        dialogView.draw(canvas)
        canvas.restore()
        out.mkdirs()
        FileOutputStream(File(out, "설정-테마-선택-대화상자.png")).use { base.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val checked = collect(dialogView).filterIsInstance<RadioButton>().count { it.isChecked }
        println("DIALOG radios=$checked size=${dialogView.measuredWidth}x${dialogView.measuredHeight}")
    }
}
