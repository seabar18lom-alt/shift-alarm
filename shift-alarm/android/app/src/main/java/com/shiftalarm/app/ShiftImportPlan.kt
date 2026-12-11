package com.shiftalarm.app

import java.time.LocalDate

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
