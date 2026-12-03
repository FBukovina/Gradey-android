package com.bukovinafilip.gradey.widgets

import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import kotlinx.serialization.json.Json
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.bukovinafilip.gradey.domain.NextLessonSelector
import com.bukovinafilip.gradey.model.AppLanguage
import com.bukovinafilip.gradey.model.NextLessonWidgetSelection
import com.bukovinafilip.gradey.model.NextLessonWidgetSnapshot
import java.time.LocalDate
import java.time.ZoneId

class NextLessonWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextLessonWidget()

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_LOCALE_CHANGED) WidgetRefreshWorker.requestRefresh(context)
        else super.onReceive(context, intent)
    }
}

class NextLessonWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            key(currentState(refreshRevision)) {
                NextLessonWidgetContent(localizedWidgetContext(context), NextLessonSelector.select(WidgetSnapshotStore.load(context)))
            }
        }
    }

    internal companion object {
        private val refreshRevision = longPreferencesKey("refresh_revision")

        suspend fun refresh(context: Context) {
            val widget = NextLessonWidget()
            for (id in GlanceAppWidgetManager(context).getGlanceIds(NextLessonWidget::class.java)) {
                updateAppWidgetState(context, id) { it[refreshRevision] = (it[refreshRevision] ?: 0L) + 1 }
                widget.update(context, id)
            }
        }
    }
}

@Composable
private fun NextLessonWidgetContent(context: Context, selection: NextLessonWidgetSelection) {
    GlanceTheme {
        NextLessonWidgetSurface(context, selection)
    }
}

@Composable
private fun NextLessonWidgetSurface(context: Context, selection: NextLessonWidgetSelection) {
    val (width, height) = LocalSize.current
    val compact = width < 150.dp || height < 64.dp
    val spacious = height >= 120.dp
    val hybrid = !compact && !spacious && width < 200.dp && selection is NextLessonWidgetSelection.Lesson
    val tall = height >= 160.dp
    val titleSize = when {
        compact -> 14.sp
        spacious -> 22.sp
        else -> 18.sp
    }
    val inset = R.dimen.widget_background_radius
    val verticalInset = when {
        tall -> inset
        spacious -> R.dimen.widget_medium_vertical_inset
        else -> R.dimen.widget_compact_vertical_inset
    }
    val colors = GlanceTheme.colors
    val dynamic = Build.VERSION.SDK_INT >= 31
    fun fallbackColor(id: Int) = ColorProvider(Color(context.getColor(id)))
    val background = if (dynamic) colors.widgetBackground else fallbackColor(R.color.widget_surface)
    val heading = if (dynamic) colors.onSurface else fallbackColor(R.color.widget_on_surface)
    val secondary = if (dynamic) colors.secondary else fallbackColor(R.color.widget_detail)
    val statusBackground = if (dynamic) colors.primaryContainer else fallbackColor(R.color.widget_status)
    val statusText = if (dynamic) colors.onPrimaryContainer else fallbackColor(R.color.widget_on_status)
    Column(
        modifier = GlanceModifier.fillMaxSize()
            .appWidgetBackground()
            .clickable(actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse("gradey://timetable")).setPackage(context.packageName)))
            .background(background)
            .cornerRadius(inset)
            .then(when {
                compact -> GlanceModifier.padding(horizontal = 4.dp)
                hybrid -> GlanceModifier.padding(horizontal = 12.dp, vertical = 2.dp)
                else -> GlanceModifier.padding(horizontal = inset, vertical = verticalInset)
            }),
        horizontalAlignment = if (compact) Alignment.Horizontal.CenterHorizontally else Alignment.Horizontal.Start,
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        when (selection) {
            is NextLessonWidgetSelection.Lesson -> {
                if (compact || hybrid) {
                    val subject = selection.lesson.subjectAbbrev?.takeIf(String::isNotBlank)
                        ?: selection.lesson.subjectName?.takeIf(String::isNotBlank)
                        ?: context.getString(R.string.widget_lesson)
                    Text(subject, maxLines = 1, style = TextStyle(color = heading, fontWeight = FontWeight.Medium, fontSize = titleSize))
                    val teacher = selection.lesson.teacher?.takeIf(String::isNotBlank)
                    val room = selection.lesson.room?.takeIf(String::isNotBlank)
                    val detailStyle = TextStyle(color = secondary, fontSize = 11.sp)
                    if (hybrid) {
                        selection.lesson.timeRange?.takeIf(String::isNotBlank)?.let {
                            Text(shortWidgetTimeRange(it), maxLines = 1, style = detailStyle)
                        }
                        if (room != null || teacher != null) {
                            Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                                room?.let { WidgetDetail(it, R.drawable.widget_ic_door, secondary, detailStyle) }
                                if (room != null && teacher != null) Spacer(GlanceModifier.width(8.dp))
                                teacher?.let { WidgetDetail(it, R.drawable.widget_ic_person, secondary, detailStyle) }
                            }
                        }
                    } else {
                        val showIcons = width >= 60.dp
                        teacher?.let { WidgetDetail(it, R.drawable.widget_ic_person.takeIf { showIcons }, secondary, detailStyle) }
                        room?.let { WidgetDetail(it, R.drawable.widget_ic_door.takeIf { showIcons }, secondary, detailStyle) }
                    }
                    return@Column
                }
                val label = context.getString(if (selection.timing == com.bukovinafilip.gradey.model.NextLessonWidgetTiming.CURRENT) R.string.widget_now else R.string.widget_next)
                val change = when (selection.lesson.changeKind) {
                    com.bukovinafilip.gradey.model.NextLessonWidgetChangeKind.NONE -> null
                    com.bukovinafilip.gradey.model.NextLessonWidgetChangeKind.CANCELED -> context.getString(R.string.widget_canceled)
                    com.bukovinafilip.gradey.model.NextLessonWidgetChangeKind.SUBSTITUTION -> context.getString(R.string.widget_substitution)
                    com.bukovinafilip.gradey.model.NextLessonWidgetChangeKind.ROOM_CHANGED -> context.getString(R.string.widget_room_changed)
                    com.bukovinafilip.gradey.model.NextLessonWidgetChangeKind.ADDED -> context.getString(R.string.widget_added)
                }
                Text(listOfNotNull(label, change).joinToString(" · "), maxLines = 1,
                    modifier = GlanceModifier.background(statusBackground).cornerRadius(R.dimen.widget_inner_radius)
                        .padding(horizontal = 8.dp, vertical = if (spacious) 2.dp else 1.dp),
                    style = TextStyle(color = statusText, fontWeight = FontWeight.Medium, fontSize = 11.sp))
                Spacer(GlanceModifier.height(if (spacious) 4.dp else 2.dp))
                Text(selection.lesson.subjectName?.takeIf(String::isNotBlank) ?: selection.lesson.subjectAbbrev?.takeIf(String::isNotBlank) ?: context.getString(R.string.widget_lesson),
                    maxLines = if (tall) 2 else 1, style = TextStyle(color = heading, fontWeight = FontWeight.Medium, fontSize = titleSize), modifier = GlanceModifier.fillMaxWidth())
                if (spacious) selection.lesson.teacher?.takeIf(String::isNotBlank)?.let {
                    Text(it, maxLines = 1, style = TextStyle(color = secondary, fontSize = 14.sp))
                }
                val datePrefix = lessonDatePrefix(context, selection.lesson.dayStartEpochMillis)
                Text(listOfNotNull(datePrefix, selection.lesson.timeRange?.takeIf(String::isNotBlank), selection.lesson.room?.takeIf(String::isNotBlank)?.let { context.getString(R.string.widget_room, it) }).joinToString(" · "),
                    maxLines = if (spacious) 1 else 2, style = TextStyle(color = secondary, fontSize = 14.sp))
            }
            NextLessonWidgetSelection.NoSnapshot -> EmptyWidget(context.getString(R.string.widget_open_gradey), context.getString(R.string.widget_load_timetable), titleSize, compact, spacious, heading, secondary)
            NextLessonWidgetSelection.NoLessons -> EmptyWidget(context.getString(R.string.widget_no_lessons), context.getString(R.string.widget_saved_week), titleSize, compact, spacious, heading, secondary)
            NextLessonWidgetSelection.Stale -> EmptyWidget(context.getString(R.string.widget_refresh_timetable), context.getString(R.string.widget_stale_detail), titleSize, compact, spacious, heading, secondary)
        }
    }
}

@Composable
private fun WidgetDetail(text: String, icon: Int?, color: ColorProvider, style: TextStyle) {
    Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
        if (icon != null) {
            Image(ImageProvider(icon), contentDescription = null, modifier = GlanceModifier.size(12.dp), colorFilter = ColorFilter.tint(color))
            Spacer(GlanceModifier.width(3.dp))
        }
        Text(text, maxLines = 1, style = style)
    }
}

private fun shortWidgetTimeRange(range: String): String =
    range.split('-', '–').joinToString("–") { part ->
        val time = part.trim()
        if (time.length == 5 && time.startsWith('0') && time[2] == ':') time.drop(1) else time
    }

private fun lessonDatePrefix(context: Context, dayStartEpochMillis: Long): String? {
    val zone = ZoneId.of("Europe/Prague")
    val date = java.time.Instant.ofEpochMilli(dayStartEpochMillis).atZone(zone).toLocalDate()
    return date.takeIf { it != LocalDate.now(zone) }?.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", context.resources.configuration.locales[0]))
}

@Composable
private fun EmptyWidget(title: String, subtitle: String, titleSize: TextUnit, compact: Boolean, spacious: Boolean, heading: ColorProvider, secondary: ColorProvider) {
    Text(title, maxLines = if (compact) 2 else 1, style = TextStyle(color = heading, fontWeight = FontWeight.Medium, fontSize = titleSize))
    if (!compact) {
        Spacer(GlanceModifier.height(4.dp))
        Text(subtitle, maxLines = if (spacious) 3 else 2, style = TextStyle(color = secondary, fontSize = 14.sp))
    }
}

private fun localizedWidgetContext(context: Context): Context {
    val locales = if (Build.VERSION.SDK_INT >= 33) {
        val manager = context.getSystemService(LocaleManager::class.java)
        manager.applicationLocales.takeUnless { it.isEmpty } ?: manager.systemLocales
    } else {
        val tag = AppLanguage.fromStorage(
            context.getSharedPreferences("gradey-app-preferences", 0).getString("language", null),
        ).languageTag ?: return context
        LocaleList.forLanguageTags(tag)
    }
    return context.createConfigurationContext(Configuration(context.resources.configuration).apply {
        setLocales(locales)
    })
}

object WidgetSnapshotStore {
    private val json = Json { ignoreUnknownKeys = true }
    fun load(context: Context): NextLessonWidgetSnapshot? = context.getSharedPreferences("gradey-widget", 0)
        .getString("snapshot", null)?.let { runCatching { json.decodeFromString(NextLessonWidgetSnapshot.serializer(), it) }.getOrNull() }
    suspend fun save(context: Context, snapshot: NextLessonWidgetSnapshot?) {
        val prefs = context.getSharedPreferences("gradey-widget", 0)
        if (snapshot == null) prefs.edit().clear().commit()
        else prefs.edit().putString("snapshot", json.encodeToString(NextLessonWidgetSnapshot.serializer(), snapshot)).commit()
        NextLessonWidget.refresh(context)
        scheduleWidgetRefresh(context)
    }
}
