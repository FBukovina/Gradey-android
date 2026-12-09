package com.bukovinafilip.gradey.feature.absence

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bukovinafilip.gradey.domain.AbsenceDayLesson
import com.bukovinafilip.gradey.domain.AbsencePartialDay
import com.bukovinafilip.gradey.domain.AbsenceSubjectResolution
import com.bukovinafilip.gradey.ui.GradeyColors
import com.bukovinafilip.gradey.ui.GradeyIcon
import com.bukovinafilip.gradey.ui.GradeyMetrics
import com.bukovinafilip.gradey.ui.GradeySheet
import com.bukovinafilip.gradey.ui.GradeySpacing
import com.bukovinafilip.gradey.ui.GradeyTonalButton
import com.bukovinafilip.gradey.ui.GradeyType
import com.bukovinafilip.gradey.ui.HugeIcons
import com.bukovinafilip.gradey.ui.PlainLink
import com.bukovinafilip.gradey.ui.PlainRow
import com.bukovinafilip.gradey.ui.PlainSectionTitle
import com.bukovinafilip.gradey.ui.gradeyColors
import com.bukovinafilip.gradey.ui.tabular

/** Spinner, "Calculating subject absence from timetable…" and the weeks checked (iOS `subjectProgressView`). */
@Composable
internal fun SubjectsCalculatingRow(loading: AbsenceSubjectResolution.Loading) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = GradeySpacing.xs, vertical = GradeySpacing.sm).testTag("absenceSubjectsCalculating")
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GradeySpacing.sm),
    ) {
        CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.absence_subjects_calculating), style = GradeyType.subheadline, color = MaterialTheme.colorScheme.onSurface)
            if (loading.totalWeeks > 0) Text(
                stringResource(R.string.absence_subjects_progress, loading.completedWeeks, loading.totalWeeks),
                style = GradeyType.caption.tabular(), color = MaterialTheme.gradeyColors.secondaryLabel,
            )
        }
    }
}

/** The timetable could not be loaded at all, with Try again (iOS `subjectErrorView`). */
@Composable
internal fun SubjectsErrorRow(onRetry: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = GradeySpacing.xs, vertical = GradeySpacing.sm).testTag("absenceSubjectsError"),
        verticalArrangement = Arrangement.spacedBy(GradeySpacing.xs),
    ) {
        NoticeLabel(stringResource(R.string.absence_subjects_error_title), HugeIcons.Alert02, GradeyColors.Poor)
        Text(stringResource(R.string.absence_subjects_error_no_timetable), style = GradeyType.subheadline, color = MaterialTheme.gradeyColors.secondaryLabel)
        if (onRetry != null) PlainLink(stringResource(R.string.absence_subjects_retry), onRetry, Modifier.testTag("absenceSubjectsRetry"), showsArrow = false)
    }
}

/** "Exact lessons needed", how many days and Choose lessons (iOS `manualSelectionCallout`). */
@Composable
internal fun PartialDaysCallout(count: Int, onChoose: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = GradeySpacing.xs, vertical = GradeySpacing.xs).testTag("absencePartialDaysCallout"),
        verticalArrangement = Arrangement.spacedBy(GradeySpacing.sm),
    ) {
        NoticeLabel(stringResource(R.string.absence_manual_callout_title), HugeIcons.Alert02, GradeyColors.Average)
        Text(stringResource(R.string.absence_manual_callout_message, count), style = GradeyType.subheadline, color = MaterialTheme.gradeyColors.secondaryLabel)
        if (onChoose != null) GradeyTonalButton(
            stringResource(R.string.absence_manual_callout_button), onChoose,
            Modifier.fillMaxWidth().testTag("absenceChooseLessonsButton"), icon = HugeIcons.CheckList,
        )
    }
}

/**
 * Cancel · Choose missed lessons · Save, then every partly missed day with its lessons to tick.
 * Save waits until each day has exactly as many lessons as the school counts (iOS `manualSelectionSheet`).
 */
@Composable
internal fun AbsenceLessonSelectionSheet(
    days: List<AbsencePartialDay>,
    formatters: AbsenceFormatters,
    isSaving: Boolean,
    onSave: (Map<String, Set<String>>) -> Unit,
    onDismiss: () -> Unit,
) {
    var drafts by remember(days) { mutableStateOf(days.associate { it.dateKey to it.selectedLessonIDs }) }
    val canSave = !isSaving && days.all { drafts[it.dateKey].orEmpty().size == it.requiredSelectionCount }

    GradeySheet(onDismiss = { if (!isSaving) onDismiss() }, modifier = Modifier.testTag("absenceLessonSelection")) {
        Row(Modifier.fillMaxWidth().heightIn(min = GradeyMetrics.minTouch), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                PlainLink(stringResource(R.string.absence_cancel_77dfd), onDismiss, enabled = !isSaving, showsArrow = false)
            }
            Text(
                stringResource(R.string.absence_manual_title), Modifier.weight(1.4f).semantics { heading() },
                style = GradeyType.headline, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center,
            )
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (isSaving) {
                    CircularProgressIndicator(Modifier.padding(end = GradeySpacing.sm).size(20.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp)
                } else {
                    PlainLink(
                        stringResource(R.string.absence_save), { onSave(drafts) },
                        Modifier.testTag("absenceLessonSelectionSave"), enabled = canSave, showsArrow = false,
                    )
                }
            }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(AbsenceItemSpacing)) {
            for (day in days) {
                val selected = drafts[day.dateKey].orEmpty()
                item(key = "title-${day.dateKey}", contentType = "title") {
                    Column(Modifier.padding(top = GradeySpacing.sm)) {
                        PlainSectionTitle(formatters.dayTitle(day.dateKey))
                        Text(
                            stringResource(R.string.absence_manual_selected_count, selected.size, day.requiredSelectionCount),
                            Modifier.padding(horizontal = GradeySpacing.xs).testTag("absenceLessonSelectionCount-${day.dateKey}"),
                            style = GradeyType.caption.tabular(),
                            color = if (selected.size == day.requiredSelectionCount) MaterialTheme.colorScheme.primary else MaterialTheme.gradeyColors.secondaryLabel,
                        )
                    }
                }
                items(day.lessons, key = { "${day.dateKey}-${it.id}" }, contentType = { "lesson" }) { lesson ->
                    val isSelected = lesson.id in selected
                    LessonChoiceRow(
                        lesson, isSelected, enabled = !isSaving && (isSelected || selected.size < day.requiredSelectionCount),
                        onToggle = { drafts = drafts + (day.dateKey to if (isSelected) selected - lesson.id else selected + lesson.id) },
                        modifier = Modifier.joinedListRow().testTag("absenceLessonChoice-${lesson.id}"),
                    )
                }
            }
        }
    }
}

/** Lesson number, subject and time, with a tick once picked (iOS `manualSelectionRow`). */
@Composable
private fun LessonChoiceRow(lesson: AbsenceDayLesson, isSelected: Boolean, enabled: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val secondary = MaterialTheme.gradeyColors.secondaryLabel
    PlainRow(modifier.semantics { selected = isSelected; role = Role.Checkbox }, onClick = onToggle, enabled = enabled) {
        Text(
            lesson.hourCaption.ifBlank { "–" }, Modifier.widthIn(min = HourColumnWidth),
            style = GradeyType.headline.tabular(), color = secondary, maxLines = 1,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                lesson.subjectName, style = GradeyType.subheadlineSemibold,
                color = if (enabled || isSelected) MaterialTheme.colorScheme.onSurface else secondary,
            )
            if (lesson.timeRange.isNotBlank()) Text(lesson.timeRange, style = GradeyType.caption.tabular(), color = secondary)
        }
        GradeyIcon(
            if (isSelected) HugeIcons.CheckmarkCircle02 else HugeIcons.Circle, size = 22.dp,
            tint = if (isSelected) MaterialTheme.colorScheme.primary else secondary,
        )
    }
}

private val HourColumnWidth = 24.dp
