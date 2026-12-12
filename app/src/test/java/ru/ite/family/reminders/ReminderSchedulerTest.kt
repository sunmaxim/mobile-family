package ru.ite.family.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderSchedulerTest {
    @Test
    fun requestCodeIsStableHashOfId() {
        assertEquals("e1".hashCode(), ReminderScheduler.requestCode("e1"))
        assertEquals(ReminderScheduler.requestCode("e1"), ReminderScheduler.requestCode("e1"))
        assertNotEquals(ReminderScheduler.requestCode("e1"), ReminderScheduler.requestCode("e2"))
    }

    @Test
    fun horizonLimitedToTwoWeeks() {
        val now = 1_800_000_000_000L
        val day = 24L * 60 * 60 * 1000
        assertTrue(ReminderScheduler.isWithinHorizon(now + day, now))
        assertTrue(ReminderScheduler.isWithinHorizon(now + 13 * day, now))
        assertFalse(ReminderScheduler.isWithinHorizon(now + 15 * day, now))
        assertFalse(ReminderScheduler.isWithinHorizon(now - day, now))
    }
}
