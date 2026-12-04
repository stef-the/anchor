package com.stefthe.anchor.app.ui

private const val MINUTES_PER_HOUR = 60

/** Quick-pick session lengths, in minutes. */
internal val DurationPresets = listOf(15, 25, 45, 60)

private val RING_PRESETS = listOf(15, 25, 45, MINUTES_PER_HOUR, 90, 120, 180, 240)

/**
 * Share of the ring still filled. The session's total length is not exposed to the UI, so the ring is
 * measured against the smallest standard session length that covers [minutesLeft].
 */
internal fun ringFraction(minutesLeft: Long): Float {
    if (minutesLeft <= 0) return 0f
    val total = RING_PRESETS.firstOrNull { it >= minutesLeft } ?: minutesLeft.toInt()
    return (minutesLeft.toFloat() / total).coerceIn(0f, 1f)
}

/** Big readout for the ring: value and unit, e.g. "24" "min" or "1:05" "h". */
internal fun readout(minutesLeft: Long): Pair<String, String> =
    if (minutesLeft < MINUTES_PER_HOUR) {
        minutesLeft.coerceAtLeast(0).toString() to "min"
    } else {
        "${minutesLeft / MINUTES_PER_HOUR}:${(minutesLeft % MINUTES_PER_HOUR).toString().padStart(2, '0')}" to "h"
    }
