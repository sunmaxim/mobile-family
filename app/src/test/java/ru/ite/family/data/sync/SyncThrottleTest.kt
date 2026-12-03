package ru.ite.family.data.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncThrottleTest {
    @Test
    fun firstCallAllowed() {
        val throttle = SyncThrottle(intervalMs = 60_000)
        assertTrue(throttle.tryAcquire(1_000))
    }

    @Test
    fun secondCallWithinMinuteBlocked() {
        val throttle = SyncThrottle(intervalMs = 60_000)
        assertTrue(throttle.tryAcquire(1_000))
        assertFalse(throttle.tryAcquire(1_001))
        assertFalse(throttle.tryAcquire(60_999))
    }

    @Test
    fun callAfterMinuteAllowed() {
        val throttle = SyncThrottle(intervalMs = 60_000)
        assertTrue(throttle.tryAcquire(1_000))
        assertTrue(throttle.tryAcquire(61_000))
        assertFalse(throttle.tryAcquire(61_001))
    }
}
