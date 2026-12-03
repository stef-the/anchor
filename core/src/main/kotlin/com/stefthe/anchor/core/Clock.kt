package com.stefthe.anchor.core

/** Injected time source. Never call System.currentTimeMillis() in logic. */
interface Clock {
    /** Monotonic milliseconds; only differences are meaningful. Not comparable across process restarts or reboots. */
    fun elapsedMillis(): Long

    /** Wall-clock epoch milliseconds; survives process death but can jump. */
    fun nowMillis(): Long
}

/** Controllable [Clock] for tests. */
class FakeClock(
    private var elapsedMillis: Long = 0,
    private var nowMillis: Long = 0,
) : Clock {
    override fun elapsedMillis() = elapsedMillis

    override fun nowMillis() = nowMillis

    fun advance(millis: Long) {
        elapsedMillis += millis
        nowMillis += millis
    }

    /** Moves only the monotonic counter. */
    fun advanceElapsedOnly(millis: Long) {
        elapsedMillis += millis
    }

    /** Simulates the user changing the wall clock. */
    fun setWall(millis: Long) {
        nowMillis = millis
    }

    /** Simulates the elapsed counter restarting (reboot). */
    fun setElapsed(millis: Long) {
        elapsedMillis = millis
    }
}
