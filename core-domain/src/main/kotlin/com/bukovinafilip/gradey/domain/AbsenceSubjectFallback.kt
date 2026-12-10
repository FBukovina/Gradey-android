package com.bukovinafilip.gradey.domain

import com.bukovinafilip.gradey.model.AbsencePerSubject
import com.bukovinafilip.gradey.model.AbsenceOverrideAllocation
import com.bukovinafilip.gradey.model.AbsenceResponse
import com.bukovinafilip.gradey.model.ScheduledLesson
import com.bukovinafilip.gradey.model.Subject
import com.bukovinafilip.gradey.model.TimetableWeek
import java.time.LocalDate
import java.time.Month

/** A partly missed day whose lessons the user has to pick (iOS `AbsencePartialDayCandidate`). */
data class AbsencePartialDay(
    val dateKey: String,
    val requiredSelectionCount: Int,
    val selectedLessonIDs: Set<String>,
    val lessons: List<AbsenceDayLesson>,
)

/** How the absence by subject is known when the school does not send it. */
sealed interface AbsenceSubjectResolution {
    /** The school sends the totals itself, or there is nothing to work out. */
    data object Official : AbsenceSubjectResolution

    data class Loading(val completedWeeks: Int, val totalWeeks: Int) : AbsenceSubjectResolution

    /** Worked out from the timetable; [isPartial] when some weeks could not be loaded. */
    data class Synthesized(val isPartial: Boolean, val unresolvedPartialDays: List<AbsencePartialDay>) : AbsenceSubjectResolution

    data object NoTimetable : AbsenceSubjectResolution
}

/**
 * Works out the absence by subject from the term's timetable when the school sends only days
 * (iOS `AbsenceSubjectFallback`). A whole missed day counts every lesson of that day; a partly
 * missed day counts only once the user has picked its lessons.
 */
object AbsenceSubjectFallback {
    data class Term(val start: LocalDate, val end: LocalDate, val weekStarts: List<LocalDate>)

    data class Result(val absences: List<AbsencePerSubject>, val unresolvedPartialDays: List<AbsencePartialDay>) {
        companion object { val Empty = Result(emptyList(), emptyList()) }
    }

    /** The semester of the latest absence: 1 September to 31 January or 1 February to 30 June, ending today if it is the current one. */
    fun term(absences: List<com.bukovinafilip.gradey.model.Absence>, today: LocalDate): Term {
        val latest = absences.mapNotNull { parseDate(it.date) }.maxOrNull() ?: today
        val (start, termEnd) = bounds(latest)
        val end = if (bounds(today) == start to termEnd) minOf(today, termEnd) else termEnd
        val weeks = generateSequence(TimetableDates.monday(start)) { it.plusWeeks(1) }.takeWhile { it <= TimetableDates.monday(end) }.toList()
        return Term(start, end, weeks)
    }

    fun make(
        response: AbsenceResponse,
        weeks: List<TimetableWeek>,
        subjects: List<Subject> = emptyList(),
        selectedLessonIDsByDate: Map<String, Set<String>> = emptyMap(),
        manualAllocationsByDate: Map<String, List<AbsenceOverrideAllocation>> = emptyMap(),
        validRange: ClosedRange<LocalDate>? = null,
    ): Result {
        if (response.absencesPerSubject.isNotEmpty()) return Result(response.absencesPerSubject, emptyList())
        if (response.absences.isEmpty() || weeks.isEmpty()) return Result.Empty

        val catalog = SubjectCatalog(subjects)
        val totals = LinkedHashMap<String, Total>()
        val unresolved = sortedMapOf<String, AbsencePartialDay>()
        val absenceByDate = response.absences.groupBy { AbsenceOverrideProjection.dateKey(it.date) }.mapValues { it.value.first() }
        var assignedAny = false
        val seenDates = HashSet<String>()

        for (week in weeks) {
            for (day in week.days) {
                val dateKey = day.date?.let(AbsenceOverrideProjection::dateKey) ?: continue
                val date = parseDate(dateKey) ?: continue
                if (validRange != null && date !in validRange) continue
                if (!seenDates.add(dateKey)) continue
                val lessons = AbsenceDayLessonResolver.countableLessons(week, dateKey).orEmpty()
                if (lessons.isEmpty()) continue
                val keys = lessons.map { catalog.key(it) }
                keys.forEachIndexed { index, key -> totals.getOrPut(key) { Total(catalog.displayName(lessons[index])) }.lessonsCount += 1 }

                val absence = absenceByDate[dateKey] ?: continue
                val missed = absence.unsolved + absence.ok + absence.missed
                if (missed <= 0) continue
                // A confirmed correction replaces inference for that day; it is counted below.
                if (manualAllocationsByDate[dateKey]?.let { isComplete(it, absence) } == true) continue
                if (missed >= lessons.size) {
                    keys.forEach { totals.getValue(it).base += 1 }
                    assignedAny = true
                    continue
                }
                val selected = selectedLessonIDsByDate[dateKey].orEmpty().intersect(lessons.mapTo(HashSet()) { it.id })
                if (selected.size == missed) {
                    lessons.forEachIndexed { index, lesson -> if (lesson.id in selected) totals.getValue(keys[index]).base += 1 }
                    assignedAny = true
                } else {
                    unresolved[dateKey] = AbsencePartialDay(dateKey, minOf(missed, lessons.size), selected, lessons.map(AbsenceDayLessonResolver::row))
                }
            }
        }

        for ((dateKey, allocations) in manualAllocationsByDate) {
            val absence = absenceByDate[dateKey] ?: continue
            if (!isComplete(allocations, absence)) continue
            val date = parseDate(dateKey)
            if (validRange != null && (date == null || date !in validRange)) continue
            for (allocation in allocations.filter { it.category.contributesToBase }) {
                val byID = allocation.subjectID?.takeIf { it.isNotBlank() }?.let(catalog::keyForID)?.takeIf(totals::containsKey)
                val key = byID ?: run {
                    val name = AbsenceOverrideProjection.normalizedSubjectName(allocation.subjectName)
                    totals.keys.filter { AbsenceOverrideProjection.normalizedSubjectName(totals.getValue(it).displayName) == name }.singleOrNull()
                } ?: continue
                // A subject without taught lessons has no denominator, so it stays out.
                totals.getValue(key).base += 1
                assignedAny = true
            }
        }

        if (!assignedAny && unresolved.isEmpty()) return Result.Empty
        val rows = totals.values.filter { it.lessonsCount > 0 }.map { AbsencePerSubject(it.displayName, it.lessonsCount, it.base) }
        return Result(rows, unresolved.values.toList())
    }

    private fun isComplete(allocations: List<AbsenceOverrideAllocation>, day: com.bukovinafilip.gradey.model.Absence): Boolean =
        allocations.map { it.id }.toSet().size == allocations.size &&
            com.bukovinafilip.gradey.model.AbsenceOverrideCategory.entries.all { category ->
                allocations.count { it.category == category } == AbsenceOverrideProjection.count(day, category)
            }

    private fun bounds(date: LocalDate): Pair<LocalDate, LocalDate> = when (date.month) {
        Month.JANUARY -> LocalDate.of(date.year - 1, 9, 1) to LocalDate.of(date.year, 1, 31)
        in Month.FEBRUARY..Month.AUGUST -> LocalDate.of(date.year, 2, 1) to LocalDate.of(date.year, 6, 30)
        else -> LocalDate.of(date.year, 9, 1) to LocalDate.of(date.year + 1, 1, 31)
    }

    private fun parseDate(value: String): LocalDate? = runCatching { LocalDate.parse(AbsenceOverrideProjection.dateKey(value)) }.getOrNull()

    private class Total(val displayName: String) {
        var lessonsCount = 0
        var base = 0
    }

    /** One key per timetable subject; names come from Marks when the subject matches one there. */
    private class SubjectCatalog(subjects: List<Subject>) {
        private val byID = subjects.filter { it.id.isNotBlank() }.associateBy { it.id.trim() }
        private val byText = buildMap {
            for (subject in subjects) for (value in listOf(subject.subjectInfo.name, subject.subjectInfo.abbrev)) {
                val key = AbsenceOverrideProjection.normalizedSubjectName(value)
                if (key.isNotEmpty() && key !in this) put(key, subject)
            }
        }

        fun keyForID(id: String): String = "raw-${AbsenceOverrideProjection.normalizedSubjectName(id)}"

        fun key(lesson: ScheduledLesson): String {
            val id = lesson.subjectID?.trim().orEmpty()
            return if (id.isNotEmpty()) keyForID(id) else "text-${AbsenceOverrideProjection.normalizedSubjectName(lesson.subjectName.orEmpty())}"
        }

        fun displayName(lesson: ScheduledLesson): String {
            val match = lesson.subjectID?.trim()?.let(byID::get)
                ?: listOfNotNull(lesson.subjectName, lesson.subjectAbbrev).firstNotNullOfOrNull { byText[AbsenceOverrideProjection.normalizedSubjectName(it)] }
            return match?.displayName ?: lesson.subjectName?.takeIf { it.isNotBlank() } ?: lesson.subjectAbbrev ?: lesson.subjectID.orEmpty()
        }
    }
}
