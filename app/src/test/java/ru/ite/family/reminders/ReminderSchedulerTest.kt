package ru.ite.family.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ReminderSchedulerTest {
    @Test
    fun requestCodeIsStableHashOfId() {
        assertEquals("e1".hashCode(), ReminderScheduler.requestCode("e1"))
        assertEquals(ReminderScheduler.requestCode("e1"), ReminderScheduler.requestCode("e1"))
        assertNotEquals(ReminderScheduler.requestCode("e1"), ReminderScheduler.requestCode("e2"))
    }
}
