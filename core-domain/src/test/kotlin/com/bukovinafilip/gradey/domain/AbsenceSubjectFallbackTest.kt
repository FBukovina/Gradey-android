package com.bukovinafilip.gradey.domain

import com.bukovinafilip.gradey.model.Absence
import com.bukovinafilip.gradey.model.AbsenceDayOverride
import com.bukovinafilip.gradey.model.AbsenceOverrideAllocation
import com.bukovinafilip.gradey.model.AbsenceOverrideCategory
import com.bukovinafilip.gradey.model.AbsencePerSubject
import com.bukovinafilip.gradey.model.AbsenceResponse
import com.bukovinafilip.gradey.model.ScheduledDay
import com.bukovinafilip.gradey.model.ScheduledLesson
import com.bukovinafilip.gradey.model.Subject
import com.bukovinafilip.gradey.model.SubjectInfo
import com.bukovinafilip.gradey.model.TimetableHour
import com.bukovinafilip.gradey.model.TimetableWeek
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class AbsenceSubjectFallbackTest {
    private fun lesson(id: String, hour: String, subjectID: String, name: String) =
        ScheduledLesson(id, TimetableHour(hour, hour, "8:00", "8:45"), name, name.take(2), null, null, null, null, emptyList(), null, false, subjectID = subjectID)

    private fun day(date: String, vararg lessons: ScheduledLesson) = ScheduledDay(date, "${date}T00:00:00+02:00", 1, "", "WorkDay", lessons.toList(), false)

    private val week = TimetableWeek("2026-10-05", listOf(
        day("2026-10-05", lesson("a1", "1", "M", "Matematika"), lesson("a2", "2", "F", "Fyzika")),
        day("2026-10-06", lesson("b1", "1", "M", "Matematika"), lesson("b2", "2", "D", "Dějepis"), lesson("b3", "3", "F", "Fyzika")),
        day("2026-10-07", lesson("c1", "1", "D", "Dějepis")),
    ), emptyList())

    private val response = AbsenceResponse(percentageThreshold = 0.2, absences = listOf(
        Absence(date = "2026-10-05T00:00:00+02:00", ok = 2),
        Absence(date = "2026-10-06T00:00:00+02:00", unsolved = 1),
    ))

    private fun AbsenceSubjectFallback.Result.row(name: String) = absences.single { it.subjectName == name }

    @Test fun wholeDaysCountEveryLessonAndPartDaysWaitForAPick() {
        val result = AbsenceSubjectFallback.make(response, listOf(week))
        assertThat(result.row("Matematika")).isEqualTo(AbsencePerSubject("Matematika", 2, 1))
        assertThat(result.row("Fyzika")).isEqualTo(AbsencePerSubject("Fyzika", 2, 1))
        assertThat(result.row("Dějepis")).isEqualTo(AbsencePerSubject("Dějepis", 2, 0))
        val partial = result.unresolvedPartialDays.single()
        assertThat(partial.dateKey).isEqualTo("2026-10-06")
        assertThat(partial.requiredSelectionCount).isEqualTo(1)
        assertThat(partial.lessons.map { it.id }).containsExactly("b1", "b2", "b3").inOrder()
    }

    @Test fun aPickedLessonCountsAndClearsThePrompt() {
        val result = AbsenceSubjectFallback.make(response, listOf(week), selectedLessonIDsByDate = mapOf("2026-10-06" to setOf("b2", "gone")))
        assertThat(result.unresolvedPartialDays).isEmpty()
        assertThat(result.row("Dějepis").base).isEqualTo(1)
        assertThat(result.row("Matematika").base).isEqualTo(1)
    }

    @Test fun schoolTotalsWinAndNothingToCountGivesNothing() {
        val official = response.copy(absencesPerSubject = listOf(AbsencePerSubject("Chemie", 10, 2)))
        assertThat(AbsenceSubjectFallback.make(official, listOf(week)).absences).isEqualTo(official.absencesPerSubject)
        assertThat(AbsenceSubjectFallback.make(response, emptyList())).isEqualTo(AbsenceSubjectFallback.Result.Empty)
        assertThat(AbsenceSubjectFallback.make(AbsenceResponse(absences = listOf(Absence(date = "2026-10-05", late = 1))), listOf(week)))
            .isEqualTo(AbsenceSubjectFallback.Result.Empty)
    }

    @Test fun marksNamesTheSubjectsAndTheRangeLimitsTheLessons() {
        val subjects = listOf(Subject(subjectInfo = SubjectInfo(id = "M", abbrev = "M", name = "Matika")))
        val range = LocalDate.parse("2026-10-05")..LocalDate.parse("2026-10-05")
        val result = AbsenceSubjectFallback.make(response, listOf(week), subjects, validRange = range)
        assertThat(result.row("Matika")).isEqualTo(AbsencePerSubject("Matika", 1, 1))
        assertThat(result.absences.map { it.subjectName }).containsExactly("Matika", "Fyzika")
    }

    @Test fun aSavedCorrectionDecidesItsDay() {
        val scope = "owner:school"
        val day = response.absences[1]
        val override = AbsenceDayOverride(scope, "2026-10-06", day, listOf(
            AbsenceOverrideAllocation(id = "u1", lessonID = "b3", subjectID = "F", subjectName = "Fyzika", category = AbsenceOverrideCategory.UNSOLVED),
        ), setOf("u1"))
        val allocations = AbsenceOverrideProjection.manualAllocations(listOf(override), response, scope)
        assertThat(AbsenceOverrideProjection.manualSelections(listOf(override), response, scope)).isEqualTo(mapOf("2026-10-06" to setOf("b3")))
        val result = AbsenceSubjectFallback.make(response, listOf(week), manualAllocationsByDate = allocations)
        assertThat(result.unresolvedPartialDays).isEmpty()
        assertThat(result.row("Fyzika").base).isEqualTo(2)
        // The hidden unit then comes off the synthesized totals.
        val projected = AbsenceOverrideProjection.project(response.copy(absencesPerSubject = result.absences), listOf(override), scope)
        assertThat(projected.response.absencesPerSubject.single { it.subjectName == "Fyzika" }.base).isEqualTo(1)
    }

    @Test fun theTermIsTheSemesterOfTheLatestAbsence() {
        val term = AbsenceSubjectFallback.term(response.absences, LocalDate.parse("2026-12-08"))
        assertThat(term.start).isEqualTo(LocalDate.parse("2026-09-01"))
        assertThat(term.end).isEqualTo(LocalDate.parse("2026-12-08"))
        assertThat(term.weekStarts.first()).isEqualTo(LocalDate.parse("2026-08-31"))
        assertThat(term.weekStarts.last()).isEqualTo(LocalDate.parse("2026-12-07"))
        val past = AbsenceSubjectFallback.term(listOf(Absence(date = "2026-03-02")), LocalDate.parse("2026-12-08"))
        assertThat(past.start to past.end).isEqualTo(LocalDate.parse("2026-02-01") to LocalDate.parse("2026-06-30"))
        val summer = AbsenceSubjectFallback.term(emptyList(), LocalDate.parse("2026-07-15"))
        assertThat(summer.end).isEqualTo(LocalDate.parse("2026-06-30"))
    }
}
