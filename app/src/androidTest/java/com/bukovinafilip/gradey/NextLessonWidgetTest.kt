package com.bukovinafilip.gradey

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
}
