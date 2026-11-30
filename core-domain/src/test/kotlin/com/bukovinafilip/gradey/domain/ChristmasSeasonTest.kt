package com.bukovinafilip.gradey.domain

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.junit.Test

class ChristmasSeasonTest {
    @Test fun seasonRunsFrom29NovemberThrough24DecemberInclusive() {
        assertThat(ChristmasSeason.contains(LocalDate.of(2026, 11, 28))).isFalse()
        assertThat(ChristmasSeason.contains(LocalDate.of(2026, 11, 29))).isTrue()
        assertThat(ChristmasSeason.contains(LocalDate.of(2026, 11, 30))).isTrue()
        assertThat(ChristmasSeason.contains(LocalDate.of(2026, 12, 1))).isTrue()
        assertThat(ChristmasSeason.contains(LocalDate.of(2026, 12, 24))).isTrue()
        assertThat(ChristmasSeason.contains(LocalDate.of(2026, 12, 25))).isFalse()
        assertThat(ChristmasSeason.contains(LocalDate.of(2026, 1, 1))).isFalse()
        assertThat(ChristmasSeason.contains(LocalDate.of(2026, 6, 15))).isFalse()
    }

    @Test fun daysUntilChristmasEveCountsDownToZeroOnThe24th() {
        assertThat(ChristmasSeason.daysUntilChristmasEve(LocalDate.of(2026, 11, 29))).isEqualTo(25)
        assertThat(ChristmasSeason.daysUntilChristmasEve(LocalDate.of(2026, 12, 10))).isEqualTo(14)
        assertThat(ChristmasSeason.daysUntilChristmasEve(LocalDate.of(2026, 12, 23))).isEqualTo(1)
        assertThat(ChristmasSeason.daysUntilChristmasEve(LocalDate.of(2026, 12, 24))).isEqualTo(0)
        assertThat(ChristmasSeason.daysUntilChristmasEve(LocalDate.of(2026, 12, 25))).isEqualTo(0)
    }

    @Test fun overrideForcesThemeOnOrOffRegardlessOfDate() {
        val summer = LocalDate.of(2026, 7, 1)
        val december = LocalDate.of(2026, 12, 10)

        assertThat(ChristmasSeason.isActive(summer, ChristmasSeason.Override.AUTO)).isFalse()
        assertThat(ChristmasSeason.isActive(summer, ChristmasSeason.Override.ON)).isTrue()
        assertThat(ChristmasSeason.isActive(summer, ChristmasSeason.Override.OFF)).isFalse()

        assertThat(ChristmasSeason.isActive(december, ChristmasSeason.Override.AUTO)).isTrue()
        assertThat(ChristmasSeason.isActive(december, ChristmasSeason.Override.ON)).isTrue()
        assertThat(ChristmasSeason.isActive(december, ChristmasSeason.Override.OFF)).isFalse()

        assertThat(ChristmasSeason.Override.fromRaw("on")).isEqualTo(ChristmasSeason.Override.ON)
        assertThat(ChristmasSeason.Override.fromRaw("off")).isEqualTo(ChristmasSeason.Override.OFF)
        assertThat(ChristmasSeason.Override.fromRaw("auto")).isEqualTo(ChristmasSeason.Override.AUTO)
        assertThat(ChristmasSeason.Override.fromRaw(null)).isEqualTo(ChristmasSeason.Override.AUTO)
        assertThat(ChristmasSeason.Override.fromRaw("unknown")).isEqualTo(ChristmasSeason.Override.AUTO)
    }
}
