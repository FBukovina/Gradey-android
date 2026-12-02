package com.bukovinafilip.gradey

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonalAppIconTest {
    @Test fun pinnedShortcutsBlockBothTransitions() {
        assertFalse(SeasonalAppIcon.shouldSwitch(true, true, false) { false })
        assertFalse(SeasonalAppIcon.shouldSwitch(false, false, true) { false })
    }

    @Test fun removingAllPinsAllowsBothTransitions() {
        assertTrue(SeasonalAppIcon.shouldSwitch(true, true, false) { true })
        assertTrue(SeasonalAppIcon.shouldSwitch(false, false, true) { true })
    }

    @Test fun matchingAliasesDoNotNeedAShortcutQuery() {
        var queried = false
        val noPinnedShortcuts = { queried = true; true }
        assertFalse(SeasonalAppIcon.shouldSwitch(true, false, true, noPinnedShortcuts))
        assertFalse(SeasonalAppIcon.shouldSwitch(false, true, false, noPinnedShortcuts))
        assertFalse(queried)
    }

    @Test fun unavailableShortcutStatusPreventsSwitching() {
        assertFalse(SeasonalAppIcon.shouldSwitch(true, true, false) { throw IllegalStateException() })
    }
}
