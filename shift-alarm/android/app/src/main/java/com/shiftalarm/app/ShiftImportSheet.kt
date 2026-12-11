package com.shiftalarm.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/**
 * "Read this roster?" screen shown before an imported timetable changes any alarm.
 *
 * Recognition is never perfect, so nothing is written until the user has seen the month, the name
 * and the duty of every day, and had a chance to correct any of them. Corrections made here only
 * touch what is applied now; the file itself is never modified.
 */
class ShiftImportSheet(
    private val activity: Activity,
    private val roster: ShiftRosterParser.Roster,
    startYear: Int,
    startMonth: Int,
    private val appShiftTypes: List<String>,
    private val rememberedName: String?,
    private val fileName: String?,
    private val onApply: (year: Int, month: Int, shifts: Map<Int, String>, name: String?) -> Unit
) {
    private val navy = Color.rgb(24, 44, 89)
    private val blue = Color.rgb(53, 104, 232)
    private val gray = Color.rgb(104, 120, 145)
    private val soft = Color.rgb(240, 244, 251)

    private var year = startYear
    private var month = startMonth
    private val subjects = ShiftImportPlan.subjects(roster)
    private var subject: ShiftImportPlan.Subject? =
        subjects.firstOrNull { it.key == rememberedName } ?: subjects.firstOrNull()
    private var mapping = mutableMapOf<String, String?>()
    private val manual = mutableMapOf<Int, String?>()

    private lateinit var monthLabel: TextView
    private lateinit var summary: TextView
    private lateinit var mappingBox: LinearLayout
    private lateinit var dayBox: LinearLayout

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()

    private fun text(value: String, size: Int = 15, bold: Boolean = false, color: Int = navy) =
        TextView(activity).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun shape(color: Int, radius: Int = 12) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun assignments(): Map<Int, String> = ShiftImportPlan.assignments(roster, subject)

    private fun usableShiftTypes(): List<String> = (appShiftTypes + ShiftLabels.known).distinct()

    fun show() {
        val assignments = assignments()
        mapping = ShiftImportPlan.defaultMapping(ShiftImportPlan.labels(assignments)).toMutableMap()

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(14))
        }

        root.addView(text("${roster.year ?: year}년 ${roster.month ?: month} 근무표", 12, false, gray))
        if (!fileName.isNullOrBlank()) root.addView(text(fileName, 11, false, gray), margins(0, 2, 0, 8))

        // Month, in case the file did not say it clearly.
        val monthRow = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        monthRow.addView(Button(activity).apply {
            text = "‹"; setTextSize(20f)
            setOnClickListener { shiftMonth(-1) }
        }, LinearLayout.LayoutParams(dp(48), dp(46)))
        monthLabel = text("", 20, true).apply { gravity = Gravity.CENTER }
        monthRow.addView(monthLabel, LinearLayout.LayoutParams(0, -2, 1f))
        monthRow.addView(Button(activity).apply {
            text = "›"; setTextSize(20f)
            setOnClickListener { shiftMonth(1) }
        }, LinearLayout.LayoutParams(dp(48), dp(46)))
        root.addView(monthRow)

        // Whose duties? Only for rosters that hold more than one person.
        if (subjects.size > 1) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(4), 0, dp(8))
            }
            row.addView(text("누구 근무표인가요?", 13, true, gray))
            val spinner = Spinner(activity).apply {
                adapter = ArrayAdapter(
                    activity, android.R.layout.simple_spinner_dropdown_item,
                    subjects.map { it.label }
                )
                setSelection(subjects.indexOfFirst { it.key == subject?.key }.coerceAtLeast(0))
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                        val picked = subjects.getOrNull(position) ?: return
                        if (picked.key == subject?.key) return
                        subject = picked
                        manual.clear()
                        val next = assignments()
                        mapping = ShiftImportPlan.defaultMapping(ShiftImportPlan.labels(next)).toMutableMap()
                        render()
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) {}
                }
            }
            row.addView(spinner)
            root.addView(row)
        }

        summary = text("", 13, false, gray)
        root.addView(summary, margins(0, 2, 0, 8))

        if (roster.roles.size >= 2) {
            root.addView(Button(activity).apply {
                text = "위·아래가 반대인가요? 주간↔야간 바꾸기"
                setTextSize(12f)
                setOnClickListener { swapRoles() }
            }, margins(0, 0, 0, 8))
        }

        mappingBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        root.addView(mappingBox)

        root.addView(text("날짜별 근무 (눌러서 고칠 수 있어요)", 13, true, gray), margins(0, 12, 0, 4))
        dayBox = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        root.addView(dayBox)

        if (roster.notes.isNotEmpty()) {
            root.addView(text("확인해 주세요", 13, true, gray), margins(0, 14, 0, 3))
            for (note in roster.notes) {
                root.addView(text("· $note", 12, false, gray))
            }
        }
        root.addView(
            text("적용하면 이 달의 근무가 위 내용으로 바뀌어요. 인식되지 않은 날짜는 그대로 둡니다.", 11, false, gray),
            margins(0, 12, 0, 0)
        )

        val dialog = AlertDialog.Builder(activity)
            .setTitle("근무표 인식 결과")
            .setView(ScrollView(activity).apply { addView(root) })
            .setNegativeButton("취소", null)
            .setPositiveButton("이대로 적용", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val resolved = resolvedShifts()
                if (resolved.isEmpty()) {
                    Toast.makeText(activity, "적용할 근무가 없어요. 위에서 근무를 골라 주세요", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                onApply(year, month, resolved, subject?.key)
                dialog.dismiss()
            }
        }
        dialog.show()
        render()
    }

    private fun margins(left: Int, top: Int, right: Int, bottom: Int) =
        LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(left), dp(top), dp(right), dp(bottom)) }

    private fun shiftMonth(delta: Int) {
        val target = YearMonth.of(year, month).plusMonths(delta.toLong())
        year = target.year
        month = target.monthValue
        render()
    }

    private fun resolvedLabel(day: Int): String? {
        if (manual.containsKey(day)) return manual[day]
        val raw = assignments()[day] ?: return null
        return if (mapping.containsKey(raw)) mapping[raw] else ShiftLabels.canonical(raw)
    }

    private fun resolvedShifts(): Map<Int, String> {
        val result = mutableMapOf<Int, String>()
        for (day in 1..lengthOfMonth()) {
            val label = resolvedLabel(day) ?: continue
            result[day] = label
        }
        return result
    }

    private fun lengthOfMonth(): Int = YearMonth.of(year, month).lengthOfMonth()

    private fun swapRoles() {
        mapping = mapping.mapValues { (_, target) ->
            when (target) {
                ShiftLabels.DAY -> ShiftLabels.NIGHT
                ShiftLabels.NIGHT -> ShiftLabels.DAY
                else -> target
            }
        }.toMutableMap()
        manual.clear()
        render()
    }

    private fun render() {
        monthLabel.text = YearMonth.of(year, month).format(DateTimeFormatter.ofPattern("yyyy년 M월"))
        renderMapping()
        renderDays()
        renderSummary()
    }

    private fun renderSummary() {
        val resolved = resolvedShifts()
        val counts = resolved.values.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }
            .joinToString(" · ") { "${it.key} ${it.value}" }
        val total = lengthOfMonth()
        val known = assignments().size
        summary.text = buildString {
            append("이 달 ${total}일 중 ")
            append(if (known == 0) "읽은 날짜가 없어요" else "${known}일을 읽었어요")
            if (counts.isNotEmpty()) append("  ·  적용 $counts")
        }
    }

    private fun renderMapping() {
        mappingBox.removeAllViews()
        val labels = ShiftImportPlan.labels(assignments())
        if (labels.isEmpty()) return
        mappingBox.addView(text("읽은 근무 이름", 13, true, gray), margins(0, 4, 0, 3))
        val choices = listOf("적용 안 함") + usableShiftTypes()
        for (label in labels) {
            val row = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(text("“$label”", 15, true), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(text("→", 14, false, gray), LinearLayout.LayoutParams(dp(26), -2))
            val spinner = Spinner(activity).apply {
                adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, choices)
                val target = if (mapping.containsKey(label)) mapping[label] else ShiftLabels.canonical(label)
                setSelection((choices.indexOf(target)).coerceAtLeast(0))
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                        mapping[label] = if (position <= 0) null else choices[position]
                        renderDays()
                        renderSummary()
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) {}
                }
            }
            row.addView(spinner, LinearLayout.LayoutParams(dp(130), dp(44)))
            mappingBox.addView(row)
        }
    }

    private fun renderDays() {
        dayBox.removeAllViews()
        val monthValue = YearMonth.of(year, month)
        for (day in 1..monthValue.lengthOfMonth()) {
            val date = monthValue.atDay(day)
            val label = resolvedLabel(day)
            val row = LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(5), dp(8), dp(5))
                background = shape(if (day % 2 == 0) soft else Color.WHITE, 10)
            }
            row.addView(
                text("${day}일 " + weekdayName(date), 14, false, if (label == null) gray else navy),
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            row.addView(
                Button(activity).apply {
                    text = label ?: "인식 안 됨"
                    setTextSize(13f)
                    setTextColor(if (label == null) gray else navy)
                    setOnClickListener { pickDay(day) }
                },
                LinearLayout.LayoutParams(dp(126), dp(40))
            )
            dayBox.addView(row, margins(0, 1, 0, 1))
        }
    }

    private fun weekdayName(date: LocalDate): String =
        arrayOf("월", "화", "수", "목", "금", "토", "일")[date.dayOfWeek.value - 1]

    private fun pickDay(day: Int) {
        val choices = usableShiftTypes() + listOf("적용 안 함", "직접 입력…")
        val current = resolvedLabel(day)
        AlertDialog.Builder(activity)
            .setTitle("${month}월 ${day}일 근무")
            .setSingleChoiceItems(choices.toTypedArray(), choices.indexOf(current)) { dialog, which ->
                when {
                    which == choices.size - 1 -> {
                        dialog.dismiss()
                        pickCustomShift(day)
                    }

                    which == choices.size - 2 -> {
                        manual[day] = null
                        dialog.dismiss()
                        renderDays(); renderSummary()
                    }

                    else -> {
                        manual[day] = choices[which]
                        dialog.dismiss()
                        renderDays(); renderSummary()
                    }
                }
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun pickCustomShift(day: Int) {
        val entry = EditText(activity).apply {
            hint = "예: 교육, 당직"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine()
        }
        AlertDialog.Builder(activity)
            .setTitle("${month}월 ${day}일 근무 이름")
            .setView(entry)
            .setNegativeButton("취소", null)
            .setPositiveButton("정하기") { _, _ ->
                val value = entry.text.toString().trim()
                if (value.isBlank()) return@setPositiveButton
                manual[day] = value.take(20)
                renderDays(); renderSummary()
            }
            .show()
    }
}
