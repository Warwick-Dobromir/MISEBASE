package com.culinary.startup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.LocalDate

class StartupGreetingProviderTest {
    @Test
    fun timeSegmentsFollowSevenConfiguredWindows() {
        assertEquals(GreetingTimeSegment.LATE, GreetingTimeSegment.fromHour(4))
        assertEquals(GreetingTimeSegment.DAWN, GreetingTimeSegment.fromHour(5))
        assertEquals(GreetingTimeSegment.MORNING, GreetingTimeSegment.fromHour(8))
        assertEquals(GreetingTimeSegment.PREPARATION, GreetingTimeSegment.fromHour(10))
        assertEquals(GreetingTimeSegment.MIDDAY, GreetingTimeSegment.fromHour(12))
        assertEquals(GreetingTimeSegment.AFTERNOON, GreetingTimeSegment.fromHour(15))
        assertEquals(GreetingTimeSegment.EVENING, GreetingTimeSegment.fromHour(17))
        assertEquals(GreetingTimeSegment.LATE, GreetingTimeSegment.fromHour(21))
    }

    @Test
    fun calendarMakeupWorkdayOverridesWeekendHoliday() {
        val result =
            classifyDay(
                LocalDate.of(2026, 10, 3),
                listOf(
                    GreetingCalendarEvent("国庆节", "中国节假日"),
                    GreetingCalendarEvent("调休上班", "工作安排"),
                ),
            )

        assertEquals(GreetingDayType.WORKDAY, result)
    }

    @Test
    fun holidayCalendarEventOverridesOrdinaryWeekday() {
        val result =
            classifyDay(
                LocalDate.of(2026, 11, 30),
                listOf(GreetingCalendarEvent("圣诞节", "Public Holidays")),
            )

        assertEquals(GreetingDayType.HOLIDAY, result)
    }

    @Test
    fun calendarRestEventOverridesOrdinaryWeekday() {
        val result =
            classifyDay(
                LocalDate.of(2026, 11, 30),
                listOf(GreetingCalendarEvent("个人休息日", "个人日历")),
            )

        assertEquals(GreetingDayType.REST_DAY, result)
    }

    @Test
    fun absentCalendarEventsFallBackToWeekday() {
        assertEquals(GreetingDayType.WORKDAY, classifyDay(LocalDate.of(2026, 11, 30), emptyList()))
        assertEquals(GreetingDayType.REST_DAY, classifyDay(LocalDate.of(2026, 11, 29), emptyList()))
    }

    @Test
    fun randomSelectionAvoidsPreviousGreetingWhenAlternativesExist() {
        val options =
            listOf(
                GreetingOption("first", "第一句"),
                GreetingOption("second", "第二句"),
            )

        repeat(20) {
            assertNotEquals("first", chooseOption(options, "first").id)
        }
    }
}
