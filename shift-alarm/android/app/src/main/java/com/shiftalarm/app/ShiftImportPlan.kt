package com.shiftalarm.app

import java.time.LocalDate
import java.time.YearMonth

/**
 * Turns a parsed roster into the day-by-day duties that will be written to the calendar.
 *
 * The parser reports the words it saw. This object decides whose duties are being imported
 * (one person of a team table, a name line of a team calendar, or the owner of a personal
 * calendar) and which app shift type each word means. Everything is plain Kotlin so the
 * preview screen and the unit tests use exactly the same rules.
 */
object ShiftImportPlan {

    const val SINGLE = "내 근무표"

    data class Subject(val key: String, val label: String, val hint: String)

    /** Who can be imported from this roster. */
    fun subjects(roster: ShiftRosterParser.Roster): List<Subject> {
        if (roster.people.isNotEmpty()) {
            return roster.people.map { Subject(it.name, it.name, "표에서 찾은 이름") }
        }
        if (roster.days.isEmpty()) return emptyList()
        val names = roster.days.values.flatten()
            .filter { ShiftLabels.looksLikeName(it) }
            .distinct()
        val team = names.isNotEmpty() && roster.days.values.count { cell ->
            cell.all { ShiftLabels.looksLikeName(it) }
        } >= roster.days.size / 2
        return if (team && roster.roles.isNotEmpty()) {
            names.map { Subject(it, it, "달력에서 찾은 이름") }
        } else {
            listOf(Subject(SINGLE, "달력에 적힌 내 근무", "이름 없이 근무만 적힌 달력"))
        }
    }

    /** Raw duty word for each day, before it is translated into an app shift type. */
    fun assignments(roster: ShiftRosterParser.Roster, subject: Subject?): Map<Int, String> {
        if (roster.people.isNotEmpty()) {
            val person = roster.people.firstOrNull { it.name == subject?.key } ?: roster.people.first()
            return person.cells.mapNotNull { (day, cell) -> cell.firstOrNull()?.let { day to it } }.toMap()
        }
        if (roster.days.isEmpty()) return emptyMap()
        if (subject == null || subject.key == SINGLE) {
            return roster.days.mapNotNull { (day, cell) ->
                val label = cell.firstOrNull { ShiftLabels.canonical(it) != null } ?: cell.firstOrNull()
                if (label == null) null else day to label
            }.toMap()
        }
        val roles = roster.roles
        return roster.days.mapNotNull { (day, cell) ->
            val index = cell.indexOf(subject.key)
            if (index < 0) return@mapNotNull null
            val role = roles.getOrNull(index) ?: "${index + 1}번째 이름줄"
            day to role
        }.toMap()
    }

    /** Distinct raw words in the order they first appear. */
    fun labels(assignments: Map<Int, String>): List<String> =
        assignments.toSortedMap().values.distinct()

    /** What each raw word means by default (null = not recognized, the user must choose). */
    fun defaultMapping(labels: List<String>): Map<String, String?> =
        labels.associateWith { ShiftLabels.canonical(it) }

    /** How many days each raw word covers, so the confirmation screen can show the cost of a mapping. */
    fun daysByLabel(assignments: Map<Int, String>): Map<String, List<Int>> =
        assignments.entries.groupBy({ it.value }, { it.key })
            .mapValues { (_, days) -> days.sorted() }

    /**
     * Days of the month this import will not write: the cell was not read, its word was left
     * at "적용 안 함", or the user set the day back to "적용 안 함". These are the days where the
     * calendar keeps showing the repeat pattern.
     */
    fun unreadDays(
        assignments: Map<Int, String>,
        mapping: Map<String, String?>,
        year: Int,
        month: Int,
        manual: Map<Int, String?> = emptyMap()
    ): List<Int> = (1..lengthOf(year, month)).filter { day ->
        if (manual.containsKey(day)) return@filter manual[day] == null
        val raw = assignments[day] ?: return@filter true
        val target = if (mapping.containsKey(raw)) mapping[raw] else ShiftLabels.canonical(raw)
        target == null
    }

    /** What the calendar already shows on each day, used to explain the days left unwritten. */
    fun leftovers(unreadDays: List<Int>, existing: (day: Int) -> String?): Map<Int, String> =
        unreadDays.mapNotNull { day -> existing(day)?.let { day to it } }.toMap()

    /**
     * Shift types that would stay on the calendar although the file never showed them
     * ("사진에는 오프·나이트뿐인데 주간이 남는다"): the repeat pattern showing through.
     */
    fun foreignShifts(resolved: Map<Int, String>, leftovers: Map<Int, String>): Map<String, Int> {
        val imported = resolved.values.toSet()
        return leftovers.values.filter { it !in imported }.groupingBy { it }.eachCount()
    }

    private fun lengthOf(year: Int, month: Int): Int =
        runCatching { YearMonth.of(year, month).lengthOfMonth() }.getOrDefault(31)

    /**
     * Final import: day of month -> app shift type. Days whose word is not mapped are left out,
     * so an unrecognized cell is never written as a guess.
     */
    fun resolve(
        assignments: Map<Int, String>,
        mapping: Map<String, String?>
    ): Map<Int, String> = assignments.mapNotNull { (day, raw) ->
        val target = if (mapping.containsKey(raw)) mapping[raw] else ShiftLabels.canonical(raw)
        if (target == null) null else day to target
    }.toMap()

    /** Calendar dates for the resolved days, for callers that write to the calendar. */
    fun dates(year: Int, month: Int, resolved: Map<Int, String>): Map<LocalDate, String> =
        resolved.mapNotNull { (day, shift) ->
            runCatching { LocalDate.of(year, month, day) }.getOrNull()?.let { it to shift }
        }.toMap()
}
