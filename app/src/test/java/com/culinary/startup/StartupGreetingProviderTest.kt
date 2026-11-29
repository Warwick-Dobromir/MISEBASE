package com.culinary.startup

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.junit.Test

class StartupGreetingProviderTest {
    @Test
    fun timeSegmentsFollowSevenConfiguredWindows() {
        assertThat(GreetingTimeSegment.fromHour(4)).isEqualTo(GreetingTimeSegment.LATE)
        assertThat(GreetingTimeSegment.fromHour(5)).isEqualTo(GreetingTimeSegment.DAWN)
        assertThat(GreetingTimeSegment.fromHour(8)).isEqualTo(GreetingTimeSegment.MORNING)
        assertThat(GreetingTimeSegment.fromHour(10)).isEqualTo(GreetingTimeSegment.PREPARATION)
        assertThat(GreetingTimeSegment.fromHour(12)).isEqualTo(GreetingTimeSegment.MIDDAY)
        assertThat(GreetingTimeSegment.fromHour(15)).isEqualTo(GreetingTimeSegment.AFTERNOON)
        assertThat(GreetingTimeSegment.fromHour(17)).isEqualTo(GreetingTimeSegment.EVENING)
        assertThat(GreetingTimeSegment.fromHour(21)).isEqualTo(GreetingTimeSegment.LATE)
    }

    @Test
    fun calendarMakeupWorkdayOverridesWeekendHoliday() {
        val result = classifyDay(
            LocalDate.of(2026, 10, 3),
            listOf(
                GreetingCalendarEvent("国庆节", "中国节假日"),
                GreetingCalendarEvent("调休上班", "工作安排"),
            ),
        )

        assertThat(result).isEqualTo(GreetingDayType.WORKDAY)
    }

    @Test
    fun holidayCalendarEventOverridesOrdinaryWeekday() {
        val result = classifyDay(
            LocalDate.of(2026, 11, 30),
            listOf(GreetingCalendarEvent("圣诞节", "Public Holidays")),
        )

        assertThat(result).isEqualTo(GreetingDayType.HOLIDAY)
    }

    @Test
    fun calendarRestEventOverridesOrdinaryWeekday() {
        val result = classifyDay(
            LocalDate.of(2026, 11, 30),
            listOf(GreetingCalendarEvent("个人休息日", "个人日历")),
        )

        assertThat(result).isEqualTo(GreetingDayType.REST_DAY)
    }

    @Test
    fun absentCalendarEventsFallBackToWeekday() {
        assertThat(classifyDay(LocalDate.of(2026, 11, 30), emptyList()))
            .isEqualTo(GreetingDayType.WORKDAY)
        assertThat(classifyDay(LocalDate.of(2026, 11, 29), emptyList()))
            .isEqualTo(GreetingDayType.REST_DAY)
    }

    @Test
    fun randomSelectionAvoidsPreviousGreetingWhenAlternativesExist() {
        val options = listOf(
            GreetingOption("first", "第一句"),
            GreetingOption("second", "第二句"),
        )

        repeat(20) {
            assertThat(chooseOption(options, "first").id).isEqualTo("second")
        }
    }
}
