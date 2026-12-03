package app.receiptai.work

import app.receiptai.data.Period
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class RemindersTest {
    @Test fun restoresOriginalMonthDayAfterFebruary() {
        val january = ZonedDateTime.parse("2027-01-31T09:00:00+05:00")
        val february = nextRecurringDate(january, Period.MONTH, 31)
        assertEquals(28, february.dayOfMonth)
        assertEquals(january.plusMonths(2), nextRecurringDate(february, Period.MONTH, 31))
    }

    @Test fun leapYearClampPreservesAnnualDay() {
        val original = ZonedDateTime.parse("2024-02-29T09:00:00+05:00")
        val year = nextRecurringDate(original, Period.YEAR, 29)
        assertEquals(28, year.dayOfMonth)
        assertEquals(original.plusYears(4), generateSequence(year) { nextRecurringDate(it, Period.YEAR, 29) }.elementAt(3))
    }

    @Test fun weeklyDatesStayOnSameLocalDayAndTimeAcrossDst() {
        val start = ZonedDateTime.parse("2026-03-25T09:00:00+01:00[Europe/Berlin]")
        val next = nextRecurringDate(start, Period.WEEK, start.dayOfMonth)
        assertEquals(start.toLocalDate().plusWeeks(1), next.toLocalDate())
        assertEquals(start.toLocalTime(), next.toLocalTime())
        assertEquals(2 * 3600, next.offset.totalSeconds)
    }
}
