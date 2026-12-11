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
 *
 * A personal calendar has a duty on every day, so a day without a duty is a day the phone could
 * not read. Those days are never written, which means the repeat pattern keeps showing through
 * them (a 주주야야휴무 pattern would put 주간 on a day the photo calls 오프). The screen says how
 * many days that is and which duties stay, and applying asks once more before they are left.
 */
class ShiftImportSheet(
    private val activity: Activity,
    private val roster: ShiftRosterParser.Roster,
    startYear: Int,
    startMonth: Int,
    private val appShiftTypes: List<String>,
    private val rememberedName: String?,
    private val fileName: String?,
    private val existingShift: (year: Int, month: Int, day: Int) -> String? = { _, _, _ -> null },
    private val onApply: (year: Int, month: Int, shifts: Map<Int, String>, name: String?) -> Unit
) {
    private val navy = Color.rgb(24, 44, 89)
    private val blue = Color.rgb(53, 104, 232)
    private val gray = Color.rgb(104, 120, 145)
    private val soft = Color.rgb(240, 244, 251)
    private val warn = Color.rgb(178, 82, 18)
    private val warnSoft = Color.rgb(255, 241, 227)

    private var year = startYear
    private var month = startMonth
    private val subjects = ShiftImportPlan.subjects(roster)
    private var subject: ShiftImportPlan.Subject? =
        subjects.firstOrNull { it.key == rememberedName } ?: subjects.firstOrNull()
    private var mapping = mutableMapOf<String, String?>()
    private val manual = mutableMapOf<Int, String?>()
    private var onlyUnread = false

    private lateinit var monthLabel: TextView
    private lateinit var summary: TextView
    private lateinit var attention: LinearLayout
    private lateinit var mappingBox: LinearLayout
    private lateinit var dayBox: LinearLayout
    private lateinit var footer: TextView
    private lateinit var sheetDialog: AlertDialog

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

    /**
     * A roster that belongs to one person — a calendar without names, or a table row for one name.
     * Every day should carry a duty there, so a day without one was not read.
     */
    private fun isPersonalCalendar(): Boolean = when {
        roster.people.isNotEmpty() -> roster.people.size == 1
        subjects.size > 1 -> false
        else -> subject?.key == ShiftImportPlan.SINGLE
    }

    fun show() {
        val assignments = assignments()
        mapping = ShiftImportPlan.defaultMapping(ShiftImportPlan.labels(assignments)).toMutableMap()

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(14))
        }

        root.addView(text("읽은 근무표", 12, false, gray))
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
                        onlyUnread = false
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

        attention = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        root.addView(attention)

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
        footer = text("", 11, false, gray)
        root.addView(footer, margins(0, 12, 0, 0))

        sheetDialog = AlertDialog.Builder(activity)
            .setTitle("근무표 인식 결과")
            .setView(ScrollView(activity).apply { addView(root) })
            .setNegativeButton("취소", null)
            .setPositiveButton("이대로 적용", null)
            .create()
        sheetDialog.setOnShowListener {
            sheetDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { onApplyPressed() }
        }
        sheetDialog.show()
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

    /** Days that will keep whatever the calendar already shows. */
    private fun unreadDays(): List<Int> =
        ShiftImportPlan.unreadDays(assignments(), mapping, year, month, manual)

    private fun leftoversOf(unread: List<Int>): Map<Int, String> =
        ShiftImportPlan.leftovers(unread) { day -> existingShift(year, month, day) }

    private fun countText(values: Collection<String>): String =
        values.groupingBy { it }.eachCount().entries
            .sortedByDescending { it.value }
            .joinToString(" · ") { "${it.key} ${it.value}" }

    private fun dayListText(days: List<Int>): String = days.joinToString(" · ") { "${it}일" }

    /** "‘주간’ 1일" for the shift types that only the repeat pattern has. */
    private fun foreignText(foreign: Map<String, Int>): String =
        foreign.entries.sortedByDescending { it.value }
            .joinToString(" · ") { "'${it.key}' ${it.value}일" }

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
        renderSummary()
        renderAttention()
        renderMapping()
        renderDays()
        renderFooter()
    }

    private fun refresh() {
        renderSummary()
        renderAttention()
        renderDays()
        renderFooter()
    }

    private fun renderSummary() {
        val resolved = resolvedShifts()
        val count = countText(resolved.values)
        val total = lengthOfMonth()
        val unread = unreadDays().size
        summary.text = if (isPersonalCalendar()) {
            buildString {
                append("이 달 ${total}일 중 ${resolved.size}일 반영")
                if (unread > 0) append("  ·  확인 필요 ${unread}일")
                if (count.isNotEmpty()) append("  ·  $count")
            }
        } else {
            val known = assignments().size
            buildString {
                append("이 달 ${total}일 중 ")
                append(if (known == 0) "읽은 날짜가 없어요" else "${known}일을 읽었어요")
                if (count.isNotEmpty()) append("  ·  적용 $count")
            }
        }
    }

    /**
     * The days that stay untouched. On a personal calendar a day without a duty means the phone
     * could not read it, and the repeat pattern (주간·야간·휴무) shows through — which is exactly
     * what looks like "a duty the photo never had".
     */
    private fun renderAttention() {
        attention.removeAllViews()
        if (!isPersonalCalendar()) return
        val unread = unreadDays()
        if (unread.isEmpty()) return
        val leftover = leftoversOf(unread)
        val leftoversText = countText(leftover.values)
        val foreign = ShiftImportPlan.foreignShifts(resolvedShifts(), leftover)

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(warnSoft, 14)
            setPadding(dp(12), dp(10), dp(12), dp(8))
        }
        box.addView(text("확인 필요 ${unread.size}일", 15, true, warn))
        box.addView(text(dayListText(unread), 13, true, navy), margins(0, 3, 0, 3))
        box.addView(
            text(
                if (leftoversText.isBlank())
                    "사진에서 근무를 읽지 못한 날이에요. 이 날들은 지금 근무가 그대로 남습니다."
                else "사진에서 근무를 읽지 못한 날이에요. 이 날들은 지금 근무($leftoversText)가 그대로 남습니다.",
                12, false, gray
            )
        )
        if (foreign.isNotEmpty()) {
            box.addView(
                text(
                    "사진에 없던 ${foreignText(foreign)}이 남아요 — 반복 근무 패턴이 보이는 날이에요.",
                    12, true, warn
                ),
                margins(0, 4, 0, 0)
            )
        }
        box.addView(Button(activity).apply {
            text = if (onlyUnread) "전체 날짜 보기" else "확인 필요한 날만 보기"
            setTextSize(12f)
            setOnClickListener {
                onlyUnread = !onlyUnread
                renderAttention()
                renderDays()
            }
        }, margins(0, 2, 0, 0))
        attention.addView(box, margins(0, 0, 0, 8))
    }

    private fun renderMapping() {
        mappingBox.removeAllViews()
        val assignments = assignments()
        val labels = ShiftImportPlan.labels(assignments)
        if (labels.isEmpty()) return
        val days = ShiftImportPlan.daysByLabel(assignments)
        mappingBox.addView(text("읽은 근무 이름", 13, true, gray), margins(0, 4, 0, 3))
        val choices = listOf("적용 안 함") + usableShiftTypes()
        for (label in labels) {
            val target = if (mapping.containsKey(label)) mapping[label] else ShiftLabels.canonical(label)
            val count = days[label]?.size ?: 0
            val row = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
            val dayNumbers = days[label].orEmpty()
            val labelText = if (dayNumbers.isNotEmpty() && dayNumbers.size <= 3)
                "“$label”  ${count}일 (${dayNumbers.joinToString(",")}일)"
            else "“$label”  ${count}일"
            row.addView(
                text(
                    labelText,
                    15, true,
                    if (target == null) warn else navy
                ),
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            row.addView(text("→", 14, false, gray), LinearLayout.LayoutParams(dp(26), -2))
            val spinner = Spinner(activity).apply {
                adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, choices)
                setSelection((choices.indexOf(target)).coerceAtLeast(0))
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                        mapping[label] = if (position <= 0) null else choices[position]
                        refresh()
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
        val showUnreadOnly = onlyUnread && isPersonalCalendar()
        val days = (1..monthValue.lengthOfMonth())
            .filter { day -> !showUnreadOnly || resolvedLabel(day) == null }
        if (days.isEmpty()) {
            dayBox.addView(text("모든 날짜의 근무를 읽었어요.", 13, false, gray))
            return
        }
        for (day in days) {
            val date = monthValue.atDay(day)
            val label = resolvedLabel(day)
            val needsLook = label == null && isPersonalCalendar()
            val row = LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(5), dp(8), dp(5))
                background = shape(
                    when {
                        needsLook -> warnSoft
                        day % 2 == 0 -> soft
                        else -> Color.WHITE
                    },
                    10
                )
            }
            row.addView(
                text(
                    "${day}일 " + weekdayName(date),
                    14, needsLook,
                    when {
                        needsLook -> warn
                        label == null -> gray
                        else -> navy
                    }
                ),
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            row.addView(
                Button(activity).apply {
                    text = when {
                        label != null -> label
                        needsLook -> "확인 필요"
                        else -> "인식 안 됨"
                    }
                    setTextSize(13f)
                    setTextColor(
                        when {
                            needsLook -> warn
                            label == null -> gray
                            else -> navy
                        }
                    )
                    setOnClickListener { pickDay(day) }
                },
                LinearLayout.LayoutParams(dp(126), dp(40))
            )
            dayBox.addView(row, margins(0, 1, 0, 1))
        }
    }

    private fun renderFooter() {
        footer.text = if (isPersonalCalendar()) {
            val unread = unreadDays().size
            if (unread == 0) "적용하면 이 달의 근무가 위 내용으로 바뀌어요."
            else "적용하면 읽은 ${resolvedShifts().size}일만 바뀌고, 확인 필요 ${unread}일은 지금 근무가 그대로 남아요."
        } else {
            "적용하면 이 달의 근무가 위 내용으로 바뀌어요. 인식되지 않은 날짜는 그대로 둡니다."
        }
    }

    private fun weekdayName(date: LocalDate): String =
        arrayOf("월", "화", "수", "목", "금", "토", "일")[date.dayOfWeek.value - 1]

    /**
     * Pressing apply: on a personal calendar the days that were not read are spelled out once more,
     * so nobody ends up with a month that silently mixes the photo and the old repeat pattern.
     */
    private fun onApplyPressed() {
        val resolved = resolvedShifts()
        if (resolved.isEmpty()) {
            Toast.makeText(activity, "적용할 근무가 없어요. 위에서 근무를 골라 주세요", Toast.LENGTH_LONG).show()
            return
        }
        val unread = if (isPersonalCalendar()) unreadDays() else emptyList()
        if (unread.isEmpty()) {
            deliver(resolved)
            return
        }
        val leftover = leftoversOf(unread)
        val leftoversText = countText(leftover.values)
        val foreign = ShiftImportPlan.foreignShifts(resolved, leftover)
        val message = buildString {
            append("사진에서 근무를 읽지 못한 날이 ${unread.size}일이에요.\n\n")
            append(dayListText(unread))
            append("\n\n")
            if (leftoversText.isBlank()) append("이 날들은 지금 근무가 그대로 남습니다.")
            else append("이 날들은 지금 근무($leftoversText)가 그대로 남습니다.")
            if (foreign.isNotEmpty()) {
                append("\n사진에 없던 ${foreignText(foreign)}도 남아요. 반복 근무 패턴이 보입니다.")
            }
            append("\n\n“휴무로 채우기”를 누르면 이 날들이 휴무로 바뀝니다.")
        }
        AlertDialog.Builder(activity)
            .setTitle("확인 필요 ${unread.size}일")
            .setMessage(message)
            .setPositiveButton("그대로 적용") { _, _ -> deliver(resolved) }
            .setNeutralButton("휴무로 채우기") { _, _ ->
                deliver(resolved + unread.associateWith { ShiftLabels.OFF })
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun deliver(shifts: Map<Int, String>) {
        onApply(year, month, shifts, subject?.key)
        sheetDialog.dismiss()
    }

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
                        refresh()
                    }

                    else -> {
                        manual[day] = choices[which]
                        dialog.dismiss()
                        refresh()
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
                refresh()
            }
            .show()
    }
}
