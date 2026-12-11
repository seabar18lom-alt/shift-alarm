package com.shiftalarm.app

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * One recognized piece of text on a page. [left]/[top] are measured from the top-left corner of
 * the page in the same unit as `pageWidth`/`pageHeight` (pixels for a photo, points for a PDF).
 */
data class TextBlock(
    val text: String,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

/**
 * Turns the raw text of a shift roster into day-by-day duty information.
 *
 * Nothing here touches Android or a file: the caller supplies the words an OCR engine or a PDF
 * text layer produced, and this object decides what kind of roster it is looking at.
 *
 * Supported shapes
 *  - 달력형: a month grid (일~토 columns) whose cells hold one duty word ("오프", "나이트", …),
 *    possibly with personal memos under it.
 *  - 달력형(팀): a month grid whose cells hold the names of the people on duty, one name per line
 *    ("주간" line, "야간" line).
 *  - 가로형: a table with names down the left column and days 1..31 across the top.
 *
 * The date of a calendar cell is read from its grid position (a week is always seven cells), so
 * a mistyped date number inside the cell cannot move a duty to the wrong day. When the printed
 * number disagrees with the grid, the grid wins and a note is left for the preview screen.
 */
object ShiftRosterParser {

    data class Page(val blocks: List<TextBlock>, val width: Float, val height: Float)

    enum class Kind { CALENDAR, TABLE, UNKNOWN }

    /** A person row of a wide table: the duties written under each day. */
    data class Person(val name: String, val cells: Map<Int, List<String>>)

    data class Roster(
        val year: Int?,
        val month: Int?,
        val kind: Kind,
        /** 달력형: day of month -> the texts found inside that cell, top to bottom. */
        val days: Map<Int, List<String>>,
        /** 달력형(팀): the duty of each name line, top to bottom ("주간", "야간"). */
        val roles: List<String>,
        /** 가로형: one entry per person. */
        val people: List<Person>,
        val notes: List<String>
    ) {
        val isEmpty: Boolean get() = days.isEmpty() && people.isEmpty()
        val filledDays: Int get() = if (people.isEmpty()) days.size else people.maxOfOrNull { it.cells.size } ?: 0
    }

    private const val MAX_NOTES = 6
    private const val DUP_TOLERANCE = 0.0025f

    private data class Item(val text: String, val cx: Float, val cy: Float, val w: Float, val h: Float) {
        val left get() = cx - w / 2f
        val top get() = cy - h / 2f
        val right get() = cx + w / 2f
        val bottom get() = cy + h / 2f
    }

    private data class Column(val index: Int, val cx: Float)
    private data class Header(val columns: List<Column>, val bottom: Float)

    private val dayNumber = Regex("^(\\d{1,2})[.)]?$")
    private val whitespace = Regex("\\s+")

    private val weekdayTokens: Map<String, Int> = buildMap {
        put("일", 0); put("월", 1); put("화", 2); put("수", 3); put("목", 4); put("금", 5); put("토", 6)
        put("sun", 0); put("mon", 1); put("tue", 2); put("wed", 3); put("thu", 4); put("fri", 5); put("sat", 6)
        put("sunday", 0); put("monday", 1); put("tuesday", 2); put("wednesday", 3)
        put("thursday", 4); put("friday", 5); put("saturday", 6)
    }

    private val headerStopWords = setOf(
        "이름", "성명", "직원", "직원명", "근무자", "담당", "담당자", "부서", "팀", "팀명",
        "날짜", "요일", "구분", "비고", "근무", "근무일", "근무표", "일정", "시간표", "월일",
        "연번", "번호", "no", "name", "staff", "employee", "date", "day", "shift", "total", "합계", "계"
    )

    private fun normalize(text: String): String = text.replace(whitespace, " ").trim()

    private fun Item.looksNumeric(): Boolean = dayNumber.matches(text)

    /**
     * Parses one page. [fallbackYear]/[fallbackMonth] are used only to report a month when the
     * page does not carry one (the preview lets the user correct it).
     */
    fun parse(page: Page, fallbackYear: Int, fallbackMonth: Int): Roster {
        val notes = mutableListOf<String>()
        val items = prepare(page)
        if (items.isEmpty()) {
            return Roster(null, null, Kind.UNKNOWN, emptyMap(), emptyList(), emptyList(),
                listOf("이 파일에서는 글자를 하나도 찾지 못했어요. 사진이 흐리거나 스캔한 PDF일 수 있어요."))
        }
        val detected = detectYearMonth(items)
        val year = detected.first ?: fallbackYear
        val month = detected.second ?: fallbackMonth
        if (detected.first == null || detected.second == null) {
            notes += if (detected.second == null) "월을 찾지 못해 이번 달 기준으로 읽었어요. 위에서 맞게 고쳐 주세요."
            else "연도를 찾지 못했어요. 위의 연도를 확인해 주세요."
        }
        val maxDay = runCatching { LocalDate.of(year, month, 1).lengthOfMonth() }.getOrDefault(31)

        val table = parseTable(items, year, month, maxDay, notes)
        if (table != null) return table

        val calendar = parseCalendar(items, year, month, maxDay, notes)
        if (calendar != null) return calendar

        return Roster(year, month, Kind.UNKNOWN, emptyMap(), emptyList(), emptyList(),
            notes + "근무표 표를 찾지 못했어요. 달력 모양이거나 이름·날짜가 있는 표여야 읽을 수 있어요.")
    }

    // ---------------------------------------------------------------- input clean-up

    private fun prepare(page: Page): List<Item> {
        if (page.width <= 0f || page.height <= 0f) return emptyList()
        val raw = page.blocks.mapNotNull { block ->
            val text = normalize(block.text)
            if (text.isEmpty()) return@mapNotNull null
            // Drop bullets, boxes and separator marks that OCR often returns on their own.
            if (text.none { it.isLetterOrDigit() || it in "일월화수목금토" }) return@mapNotNull null
            val w = block.width.coerceAtLeast(0.0005f) / page.width
            val h = block.height.coerceAtLeast(0.0005f) / page.height
            Item(text, (block.left + block.width / 2f) / page.width, (block.top + block.height / 2f) / page.height, w, h)
        }
        // The same word can be reported twice (PDFs that draw text twice, OCR overlays).
        val kept = mutableListOf<Item>()
        for (item in raw) {
            val duplicate = kept.any {
                it.text == item.text && abs(it.cx - item.cx) < DUP_TOLERANCE && abs(it.cy - item.cy) < DUP_TOLERANCE
            }
            if (!duplicate) kept.add(item)
        }
        return kept
    }

    private fun detectYearMonth(items: List<Item>): Pair<Int?, Int?> {
        val byRow = items.sortedWith(compareBy({ it.cy }, { it.cx })).joinToString(" ") { it.text }
        val compact = items.sortedWith(compareBy({ it.cy }, { it.cx })).joinToString("") { it.text }
        var year: Int? = null
        var month: Int? = null
        val patterns = listOf(
            Regex("(20\\d{2})\\s*년?\\s*(1[0-2]|0?[1-9])\\s*월"),
            Regex("(20\\d{2})\\s*[./-]\\s*(1[0-2]|0?[1-9])(?![0-9])")
        )
        for (pattern in patterns) {
            val match = pattern.find(byRow) ?: pattern.find(compact) ?: continue
            val first = match.groupValues[1].toIntOrNull()
            val second = match.groupValues[2].toIntOrNull() ?: continue
            if (first != null && first >= 2000) {
                year = first; month = second
            } else {
                year = second; month = first
            }
            break
        }
        if (year == null) year = Regex("20\\d{2}").find(compact)?.value?.toIntOrNull()
        if (month == null) {
            val monthMatch = Regex("(1[0-2]|0?[1-9])\\s*월").find(byRow)
            month = monthMatch?.groupValues?.get(1)?.toIntOrNull()
        }
        return year to month
    }

    // ---------------------------------------------------------------- calendar

    private fun parseCalendar(
        items: List<Item>,
        year: Int,
        month: Int,
        maxDay: Int,
        notes: MutableList<String>
    ): Roster? {
        val numbers = items.filter { it.looksNumeric() && it.text.toIntOrNull() in 1..31 }
        if (numbers.size < 8) return null
        val rows = clustersByY(numbers)
        if (rows.size < 2) return null

        val header = weekdayColumns(items)
        val rowCenters = rows.map { row -> row.map { it.cy }.average().toFloat() }
        val rowPitch = spacing(rowCenters) ?: 0.05f

        // Which weekday column each number sits in.
        val columns: List<Column>
        if (header != null && header.columns.size >= 4) {
            columns = header.columns
        } else {
            columns = inferColumns(numbers)
            if (columns.size < 4) return null
            notes += "요일 줄을 찾지 못해 칸 순서대로 요일을 맞췄어요."
        }
        val pitch = spacing(columns.map { it.cx }) ?: run {
            val span = (columns.last().cx - columns.first().cx)
            if (columns.size > 1) span / (columns.size - 1) else 0.1f
        }
        if (pitch <= 0f) return null

        data class Placed(val item: Item, val row: Int, val col: Int, val value: Int)
        val placed = mutableListOf<Placed>()
        var unplaced = 0
        for ((rowIndex, row) in rows.withIndex()) {
            for (item in row) {
                val value = item.text.toIntOrNull() ?: continue
                val column = nearestColumn(columns, item.cx, pitch) ?: run { unplaced++; null } ?: continue
                placed.add(Placed(item, rowIndex, column.index, value))
            }
        }
        if (placed.size < 8) return null
        if (unplaced > 2) notes += "칸 위치를 찾지 못한 숫자 ${unplaced}개는 건너뛰었어요."

        // The date of the top-left cell: date = base + 7 * row + column.
        val votes = mutableMapOf<Int, Int>()
        for (p in placed) votes.merge(p.value - 7 * p.row - p.col, 1, Int::plus)
        val base = votes.keys.maxWithOrNull(
            compareBy<Int> { candidate -> placed.count { p -> (candidate + 7 * p.row + p.col) in 1..maxDay } }
                .thenBy { votes[it] ?: 0 }
        ) ?: return null

        // If a whole week was missed by the recognizer the row below is a week off. Shift any row
        // whose printed dates disagree by a full week.
        val rowShift = mutableMapOf<Int, Int>()
        for ((row, rowItems) in placed.groupBy { it.row }) {
            val diffs = rowItems.map { it.value - (base + 7 * row + it.col) }
            val mode = diffs.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: 0
            if (mode != 0 && mode % 7 == 0) rowShift[row] = mode
        }
        if (rowShift.isNotEmpty()) notes += "빠진 주가 있어 날짜를 주 단위로 맞췄어요."
        fun dateOf(p: Placed): Int = base + 7 * p.row + p.col + (rowShift[p.row] ?: 0)

        val cells = linkedMapOf<Int, MutableList<String>>()
        val cellRow = mutableMapOf<Int, Int>()
        val cellColumn = mutableMapOf<Int, Column>()
        val mismatched = mutableListOf<String>()
        var outside = 0
        for (p in placed.sortedWith(compareBy({ it.row }, { it.col }))) {
            val date = dateOf(p)
            if (date !in 1..maxDay) { outside++; continue }
            if (p.value != date && mismatched.size < 2) {
                mismatched += "${month}월 ${date}일 칸에 '${p.item.text}'라고 적혀 있어 ${date}일로 읽었어요."
            }
            if (cellRow.containsKey(date)) continue
            cellRow[date] = p.row
            cellColumn[date] = columns.firstOrNull { it.index == p.col } ?: continue
            cells[date] = mutableListOf()
        }
        if (cells.size < max(7, maxDay / 3)) return null
        if (outside > 0) notes += "이 달이 아닌 칸 ${outside}개는 건너뛰었어요."
        notes += mismatched

        // Fill each date with the words written inside its cell.
        val namesInCell = mutableListOf<List<String>>()
        val dateItems = placed.map { it.item }.toSet()
        // Nothing above the weekday header belongs to a cell: that band holds the app toolbar,
        // the shift legend and the month title.
        val bandTopLimit = header?.let { it.bottom + rowPitch * 0.08f } ?: Float.NEGATIVE_INFINITY
        for ((date, column) in cellColumn) {
            val centerY = rowCenters.getOrNull((cellRow[date] ?: continue).coerceIn(0, rowCenters.lastIndex)) ?: continue
            val top = max(centerY - rowPitch * 0.5f, bandTopLimit)
            val bottom = centerY + rowPitch * 0.55f
            val found = items.filter { item ->
                item !in dateItems &&
                    !item.looksNumeric() &&
                    abs(item.cx - column.cx) <= pitch * 0.48f &&
                    item.cy in top..bottom
            }.sortedWith(compareBy({ it.cy }, { it.cx }))
                .map { it.text }
                .distinct()
            if (found.isNotEmpty()) {
                cells[date]?.addAll(found)
                namesInCell.add(found)
            }
        }

        val shiftCells = namesInCell.count { cell -> cell.any { ShiftLabels.canonical(it) != null } }
        val nameCells = namesInCell.count { cell -> cell.all { ShiftLabels.looksLikeName(it) } }
        val days = cells.mapValues { it.value.distinct() }
        if (days.values.all { it.isEmpty() }) return null

        if (nameCells > shiftCells) {
            val roles = teamRoles(items, cells, notes)
            return Roster(year, month, Kind.CALENDAR, days, roles, emptyList(), notes.distinct().take(MAX_NOTES))
        }
        notes += "달력에서 ${days.size}일을 읽었어요."
        return Roster(year, month, Kind.CALENDAR, days, emptyList(), emptyList(), notes.distinct().take(MAX_NOTES))
    }

    private fun weekdayColumns(items: List<Item>): Header? {
        val tokens = items.mapNotNull { item ->
            val key = item.text.lowercase()
            val index = weekdayTokens[key] ?: return@mapNotNull null
            index to item
        }
        if (tokens.size < 4) return null
        val clusters = clustersByY(tokens.map { it.second })
        val headerRow = clusters.maxByOrNull { cluster ->
            cluster.mapNotNull { item -> weekdayTokens[item.text.lowercase()] }.distinct().size
        } ?: return null
        val distinct = headerRow.mapNotNull { item -> weekdayTokens[item.text.lowercase()] }.distinct().size
        if (distinct < 4) return null
        val sortedHeader = headerRow.filter { weekdayTokens.containsKey(it.text.lowercase()) }.sortedBy { it.cx }
        if (sortedHeader.size < 4) return null
        // Column position comes from the horizontal spacing, so a weekday label the recognizer
        // missed does not shift every day after it.
        val gaps = sortedHeader.zipWithNext { a, b -> b.cx - a.cx }.filter { it > 0.001f }.sorted()
        val pitch = if (gaps.isEmpty()) return null else gaps[gaps.size / 2]
        val origin = sortedHeader.first().cx
        val columns = sortedHeader.map { item ->
            Column(Math.round((item.cx - origin) / pitch), item.cx)
        }.distinctBy { it.index }.filter { it.index in 0..6 }.sortedBy { it.cx }
        if (columns.size < 4) return null
        val bottom = headerRow.maxOf { it.bottom }
        return Header(columns, bottom)
    }

    private fun inferColumns(numbers: List<Item>): List<Column> {
        val sorted = numbers.sortedBy { it.cx }
        val gaps = sorted.zipWithNext { a, b -> b.cx - a.cx }.filter { it > 0.001f }
        val tolerance = (gaps.minOrNull() ?: 0.02f) * 0.5f
        val centers = mutableListOf<Float>()
        for (item in sorted) {
            if (centers.isEmpty() || item.cx - centers.last() > tolerance) centers.add(item.cx)
        }
        return centers.take(7).mapIndexed { index, cx -> Column(index, cx) }
    }

    private fun nearestColumn(columns: List<Column>, cx: Float, pitch: Float): Column? {
        val best = columns.minByOrNull { abs(it.cx - cx) } ?: return null
        return if (abs(best.cx - cx) <= pitch * 0.6f) best else null
    }

    /** Duty of each name line in a team calendar ("주간" above "야간"). */
    private fun teamRoles(items: List<Item>, cells: Map<Int, MutableList<String>>, notes: MutableList<String>): List<String> {
        val inCells = cells.values.flatten().toSet()
        val legend = items.filter { it.text !in inCells && ShiftLabels.canonical(it.text) != null }
            .sortedWith(compareBy({ it.cy }, { it.cx }))
            .map { it.text }
            .distinct()
        val maxLines = cells.values.maxOfOrNull { it.size } ?: 1
        val roles = when {
            legend.size >= maxLines -> legend.take(maxLines)
            legend.size == 1 && maxLines == 2 -> listOf(legend[0], ShiftLabels.NIGHT)
            else -> listOf(ShiftLabels.DAY, ShiftLabels.NIGHT).take(maxLines).also {
                notes += "범례를 찾지 못해 이름줄을 위에서부터 주간·야간으로 읽었어요."
            }
        }
        if (legend.isNotEmpty()) notes += "이름줄을 위에서부터 " + roles.joinToString("·") + " 순서로 읽었어요."
        return roles
    }

    // ---------------------------------------------------------------- wide table

    private fun parseTable(
        items: List<Item>,
        year: Int,
        month: Int,
        maxDay: Int,
        notes: MutableList<String>
    ): Roster? {
        val numbers = items.filter { it.looksNumeric() && it.text.toIntOrNull() in 1..31 }
        if (numbers.size < 8) return null
        val rows = clustersByY(numbers)
        if (rows.size > 2) return null // that is a calendar, not a header row
        val headerRow = rows.maxByOrNull { it.size } ?: return null
        val header = headerRow.mapNotNull { item ->
            val day = item.text.toIntOrNull() ?: return@mapNotNull null
            if (day !in 1..maxDay) return@mapNotNull null
            day to item
        }.distinctBy { it.first }.sortedBy { it.second.cx }
        if (header.size < 8) return null

        val pitch = spacing(header.map { it.second.cx }) ?: return null
        val firstX = header.first().second.cx
        val headerY = headerRow.map { it.cy }.average().toFloat()

        val nameItems = items.filter { item ->
            item.cx < firstX - pitch * 0.55f &&
                ShiftLabels.looksLikeName(item.text) &&
                ShiftLabels.normalize(item.text) !in headerStopWords &&
                abs(item.cy - headerY) > pitch * 0.2f
        }
        if (nameItems.isEmpty()) return null
        val nameRows = clustersByY(nameItems).map { row -> row.sortedBy { it.cx }.first() }
        val rowCenters = nameRows.map { it.cy }
        val rowPitch = spacing(rowCenters) ?: (nameRows.first().h * 1.4f)
        val dayItems = items.filter { it !in nameItems && !it.looksNumeric() && abs(it.cy - headerY) > pitch * 0.2f }

        val people = mutableListOf<Person>()
        for ((index, name) in nameRows.withIndex()) {
            val centerY = rowCenters[index]
            val cells = mutableMapOf<Int, MutableList<String>>()
            for ((day, item) in header) {
                val cell = dayItems.filter {
                    abs(it.cy - centerY) <= max(rowPitch * 0.45f, it.h * 0.8f) &&
                        abs(it.cx - item.cx) <= pitch * 0.45f
                }.minByOrNull { abs(it.cy - centerY) + abs(it.cx - item.cx) }
                if (cell != null) cells.getOrPut(day) { mutableListOf() }.add(cell.text)
            }
            if (cells.size >= 2) people.add(Person(name.text, cells.mapValues { it.value.distinct() }))
        }
        if (people.isEmpty()) return null
        notes += "가로 표에서 이름 ${people.size}명과 ${month}월 날짜 ${header.size}칸을 읽었어요."
        return Roster(year, month, Kind.TABLE, emptyMap(), emptyList(), people, notes.distinct().take(MAX_NOTES))
    }

    // ---------------------------------------------------------------- geometry helpers

    private fun clustersByY(items: List<Item>): List<List<Item>> {
        if (items.isEmpty()) return emptyList()
        val tolerance = (median(items.map { it.h }) * 0.7f).coerceAtLeast(0.004f)
        val sorted = items.sortedBy { it.cy }
        val out = mutableListOf<MutableList<Item>>()
        var sum = 0f
        for (item in sorted) {
            val last = out.lastOrNull()
            if (last != null && abs(sum / last.size - item.cy) <= tolerance) {
                last.add(item); sum += item.cy
            } else {
                out.add(mutableListOf(item)); sum = item.cy
            }
        }
        return out
    }

    private fun spacing(values: List<Float>): Float? {
        if (values.size < 2) return null
        val sorted = values.sorted()
        val gaps = sorted.zipWithNext { a, b -> b - a }.filter { it > 0.001f }.sorted()
        if (gaps.isEmpty()) return null
        return gaps[gaps.size / 2]
    }

    private fun median(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }
}
