package com.example.lockscreenquiz

/** 퀴즈가 아직 안 풀린 채 화면에 있어야 하는지. 맞히거나 비상 탈출하면 놓아 준다. */
object QuizHold {
    @Volatile private var held = false
    @Volatile private var left = false

    fun hold() {
        held = true
        left = false
    }

    fun release() {
        held = false
        left = true
    }

    fun released(): Boolean = left || !held
}

/** 강제 풀이: 한 문제라도 맞히기 전에는 닫기를 막는다. 화면이 꺼지면 다시 올리지 않는다. */
object StrictLock {
    const val EMERGENCY_TAPS = 5
    const val EMERGENCY_HOLD_MS = 3_000L

    fun canDismiss(strict: Boolean, solved: Boolean): Boolean = !strict || solved

    fun recordTap(count: Int): Int = count + 1

    fun emergencyByTaps(count: Int): Boolean = count >= EMERGENCY_TAPS

    /** 홈/최근 앱으로 나갔고, 화면은 켜져 있으며, 맞히거나 비상 탈출하지 않았을 때만 되돌린다. */
    fun shouldBringBack(
        strict: Boolean,
        solved: Boolean,
        screenOn: Boolean,
        intentionalLeave: Boolean
    ): Boolean = strict && !solved && screenOn && !intentionalLeave
}
