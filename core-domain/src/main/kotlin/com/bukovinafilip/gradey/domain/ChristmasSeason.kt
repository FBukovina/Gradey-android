package com.bukovinafilip.gradey.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Gradey's Christmas look: red brand colours, red app icon, snow and a countdown on Today.
 * Runs from 29 November through 24 December (inclusive) every year, matching iOS `ChristmasSeason`.
 */
object ChristmasSeason {
    /** Preference key for forcing the theme on or off in debug/testing builds. */
    const val OVERRIDE_KEY = "debug.christmasTheme"

    enum class Override(val rawValue: String) {
        AUTO("auto"),
        ON("on"),
        OFF("off");

        companion object {
            fun fromRaw(raw: String?): Override = entries.firstOrNull { it.rawValue == raw } ?: AUTO
        }
    }

    /** 29 November through 24 December, both inclusive. */
    fun contains(date: LocalDate): Boolean =
        (date.monthValue == 11 && date.dayOfMonth >= 29) ||
            (date.monthValue == 12 && date.dayOfMonth <= 24)

    /** Calendar days left until Christmas Eve this year; 0 on the day itself or afterwards. */
    fun daysUntilChristmasEve(from: LocalDate): Int {
        val eve = LocalDate.of(from.year, 12, 24)
        return ChronoUnit.DAYS.between(from, eve).toInt().coerceAtLeast(0)
    }

    fun isActive(date: LocalDate, override: Override = Override.AUTO): Boolean = when (override) {
        Override.ON -> true
        Override.OFF -> false
        Override.AUTO -> contains(date)
    }
}
