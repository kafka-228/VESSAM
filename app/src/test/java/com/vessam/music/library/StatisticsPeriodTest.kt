package com.vessam.music.library

import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class StatisticsPeriodTest {
    @Test fun calendarDayUsesActualHoursAcrossDaylightSavingTransitions() {
        val march = ZonedDateTime.parse("2026-03-29T12:00:00+02:00[Europe/Berlin]")
        val october = ZonedDateTime.parse("2026-10-25T12:00:00+01:00[Europe/Berlin]")
        assertEquals(23, statisticsBins(StatisticsPeriod.DAY, march).size)
        assertEquals(25, statisticsBins(StatisticsPeriod.DAY, october).size)
    }

    @Test fun binsStartAtLocalCalendarBoundariesAndCoverTheWholePeriod() {
        val now = ZonedDateTime.parse("2028-02-29T12:00:00+05:30[Asia/Kolkata]")
        val monday = ZonedDateTime.parse("2028-02-28T00:00:00+05:30[Asia/Kolkata]").toInstant().toEpochMilli()
        val week = statisticsBins(StatisticsPeriod.WEEK, now)
        assertEquals(7, week.size)
        assertEquals(monday, week.first().start)
        assertEquals(29, statisticsBins(StatisticsPeriod.MONTH, now).size)
        assertEquals(12, statisticsBins(StatisticsPeriod.YEAR, now).size)
        val old = ZonedDateTime.parse("2000-01-01T00:00:00+05:30[Asia/Kolkata]").toInstant().toEpochMilli()
        val all = statisticsBins(StatisticsPeriod.ALL, now, old)
        assertEquals(old, all.first().start)
        assertEquals(12, all.size)
        assertEquals(all.dropLast(1).map { it.end }, all.drop(1).map { it.start })
    }
}
