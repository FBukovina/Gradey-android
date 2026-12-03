package com.bukovinafilip.gradey

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.graphics.drawable.VectorDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.compose
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bukovinafilip.gradey.model.NextLessonWidgetLesson
import com.bukovinafilip.gradey.model.NextLessonWidgetSnapshot
import com.bukovinafilip.gradey.widgets.NextLessonWidget
import com.bukovinafilip.gradey.widgets.WidgetSnapshotStore
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NextLessonWidgetTest {
    @Test fun widgetKeepsItsDefaultSizeAndCanShrinkOnBothAxes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val widget = AppWidgetManager.getInstance(context).installedProviders.single {
            it.provider.packageName == context.packageName &&
                it.provider.className == "${context.packageName}.widgets.NextLessonWidgetReceiver"
        }
        val density = context.resources.displayMetrics.density

        assertEquals(AppWidgetProviderInfo.RESIZE_HORIZONTAL or AppWidgetProviderInfo.RESIZE_VERTICAL, widget.resizeMode)
        assertTrue(widget.minResizeWidth in 1..(32 * density).toInt())
        assertTrue(widget.minResizeHeight in 1..(32 * density).toInt())
        if (Build.VERSION.SDK_INT >= 31) {
            assertEquals(3, widget.targetCellWidth)
            assertEquals(1, widget.targetCellHeight)
        }
    }

    @Test fun narrowOneRowWidgetUsesShortTimeAndIconsForLessonDetails() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val oldSnapshot = WidgetSnapshotStore.load(context)
        val now = System.currentTimeMillis()
        val zone = ZoneId.of("Europe/Prague")
        val lesson = NextLessonWidgetLesson(
            id = "next",
            dayStartEpochMillis = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            startEpochMillis = now + 60_000L,
            endEpochMillis = now + 3_600_000L,
            subjectName = "Mathematics and statistics",
            subjectAbbrev = "M",
            timeRange = "08:00-08:45",
            room = "12",
            teacher = "JN",
        )

        try {
            WidgetSnapshotStore.save(context, NextLessonWidgetSnapshot(now, listOf(lesson)))
            val views = NextLessonWidget().compose(context, size = DpSize(165.dp, 95.dp))
            instrumentation.runOnMainSync {
                val root = views.apply(context, FrameLayout(context))
                val details = root.descendants().toList()
                assertEquals(listOf("M", "8:00–8:45", "12", "JN"), details.filterIsInstance<TextView>().map { it.text.toString() })
                assertEquals(2, details.filterIsInstance<ImageView>().count { it.drawable is VectorDrawable })
            }
        } finally {
            WidgetSnapshotStore.save(context, oldSnapshot)
        }
    }

    private fun View.descendants(): Sequence<View> = sequence {
        yield(this@descendants)
        if (this@descendants is ViewGroup) {
            for (index in 0 until childCount) yieldAll(getChildAt(index).descendants())
        }
    }
}
