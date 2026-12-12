package com.example.lockscreenquiz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StrictLockTest {
    @Test
    fun dismissOnlyAfterCorrectWhenStrict() {
        assertFalse(StrictLock.canDismiss(strict = true, solved = false))
        assertTrue(StrictLock.canDismiss(strict = true, solved = true))
        assertTrue(StrictLock.canDismiss(strict = false, solved = false))
    }

    @Test
    fun fiveTapsAreEmergency() {
        var taps = 0
        repeat(4) { taps = StrictLock.recordTap(taps) }
        assertFalse(StrictLock.emergencyByTaps(taps))
        taps = StrictLock.recordTap(taps)
        assertTrue(StrictLock.emergencyByTaps(taps))
        assertEquals(5, taps)
    }

    @Test
    fun bringBackOnlyWhileUnsolvedAndScreenOn() {
        assertTrue(StrictLock.shouldBringBack(true, solved = false, screenOn = true, intentionalLeave = false))
        assertFalse(StrictLock.shouldBringBack(true, solved = false, screenOn = false, intentionalLeave = false))
        assertFalse(StrictLock.shouldBringBack(true, solved = true, screenOn = true, intentionalLeave = false))
        assertFalse(StrictLock.shouldBringBack(true, solved = false, screenOn = true, intentionalLeave = true))
        assertFalse(StrictLock.shouldBringBack(false, solved = false, screenOn = true, intentionalLeave = false))
    }
}
