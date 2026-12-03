package app.receiptai.ui

import app.receiptai.data.Goal
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class GoalMathTest {
    @Test
    fun monthlyNeedIsWholeUnitsRoundedUp() {
        val today = LocalDate.of(2026, 11, 28)
        val deadline = today.plusDays(183).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val goal = Goal(name = "Отпуск", targetCents = 800_000_00, savedCents = 312_000_01, deadlineMillis = deadline, color = 0)
        val need = goalMonthlyNeededCents(goal, today)!!
        assertEquals(0L, need % 100)
        // ~6 months for 487 999.99 -> about 81 167, never below the exact share.
        assertEquals(true, need * (183 / 30.4375) >= 487_999_99)
    }
}
