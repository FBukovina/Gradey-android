package com.bukovinafilip.gradey

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ShortcutManager

/**
 * Switches between the regular and Christmas launcher icons via `<activity-alias>` components
 * (Android counterpart of iOS `SeasonalAppIcon`).
 *
 * Enabling the new alias before disabling the old one keeps a launcher icon present at all times,
 * and running on backgrounding (`onStop`) avoids interrupting an active foreground session.
 */
internal object SeasonalAppIcon {
    private const val DEFAULT_ALIAS = "com.bukovinafilip.gradey.MainActivityDefault"
    private const val CHRISTMAS_ALIAS = "com.bukovinafilip.gradey.MainActivityChristmas"

    fun apply(context: Context, isChristmas: Boolean) {
        val pm = context.packageManager
        val defaultComponent = ComponentName(context, DEFAULT_ALIAS)
        val christmasComponent = ComponentName(context, CHRISTMAS_ALIAS)
        val defaultState = pm.getComponentEnabledSetting(defaultComponent)
        val christmasState = pm.getComponentEnabledSetting(christmasComponent)

        val defaultEnabled = defaultState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            defaultState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        val christmasEnabled = christmasState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

        if (!shouldSwitch(isChristmas, defaultEnabled, christmasEnabled) {
            context.getSystemService(ShortcutManager::class.java)?.pinnedShortcuts?.isEmpty() == true
        }) return

        val enable = if (isChristmas) christmasComponent else defaultComponent
        val disable = if (isChristmas) defaultComponent else christmasComponent

        runCatching {
            pm.setComponentEnabledSetting(
                enable,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            pm.setComponentEnabledSetting(
                disable,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }

    internal fun shouldSwitch(
        isChristmas: Boolean,
        defaultEnabled: Boolean,
        christmasEnabled: Boolean,
        noPinnedShortcuts: () -> Boolean,
    ): Boolean = (defaultEnabled == isChristmas || christmasEnabled != isChristmas) &&
        runCatching(noPinnedShortcuts).getOrDefault(false)
}
