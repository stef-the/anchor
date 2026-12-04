package com.stefthe.anchor.blocking

enum class PromptMessage { TooShort, Wrong, Blocked, NoPinSet, LockRequired }

/** What the keypad view shows. [dots] is only a count of entered digits, never the digits. */
data class PromptView(
    val dots: Int,
    val message: PromptMessage? = null,
    val lockedForMillis: Long = 0,
    val ended: Boolean = false,
    val triesLeft: Int = 0,
)

/** Keypad state for the end-early prompt. Digits live only in [entry], which is wiped after each submit. */
class EndEarlyPrompt(
    private val controller: EarlyEndController,
) {
    private val entry = CharArray(MAX_DIGITS)
    private var length = 0
    private var message: PromptMessage? = null
    private var ended = false

    fun digit(c: Char): PromptView {
        if (c in '0'..'9' && length < MAX_DIGITS) entry[length++] = c
        return view()
    }

    fun backspace(): PromptView {
        if (length > 0) entry[--length] = '\u0000'
        return view()
    }

    /** Wipes anything typed, e.g. when the prompt is cancelled. */
    fun reset(): PromptView {
        wipe()
        message = null
        return view()
    }

    fun refresh(): PromptView = view()

    /** True when the session has no Partner Lock: the overlay offers a plain End session, no keypad. */
    val plainEnd: Boolean get() = !controller.partnerLock

    /** Plain end for an unlocked session. A locked session is refused by the controller. */
    fun endSession(): PromptView {
        val result = controller.endWithoutPin()
        message = if (result == EarlyEndResult.LockRequired) PromptMessage.LockRequired else null
        ended = result == EarlyEndResult.Ended || result == EarlyEndResult.NotActive
        return view()
    }

    fun submit(): PromptView {
        if (length < MIN_DIGITS) {
            message = PromptMessage.TooShort
            return view()
        }
        val result =
            try {
                controller.attempt(entry.copyOf(length))
            } finally {
                wipe()
            }
        message =
            when (result) {
                is EarlyEndResult.Wrong -> PromptMessage.Wrong
                is EarlyEndResult.Blocked -> PromptMessage.Blocked
                EarlyEndResult.NoPinSet -> PromptMessage.NoPinSet
                EarlyEndResult.LockRequired -> PromptMessage.LockRequired
                EarlyEndResult.Ended, EarlyEndResult.NotActive -> null
            }
        ended = result == EarlyEndResult.Ended || result == EarlyEndResult.NotActive
        return view()
    }

    private fun wipe() {
        entry.fill('\u0000')
        length = 0
    }

    private fun view(): PromptView =
        PromptView(
            length,
            message,
            controller.blockedForMillis(),
            ended,
            controller.remainingFreeAttempts(),
        )

    companion object {
        const val MIN_DIGITS = 6
        const val MAX_DIGITS = 64
    }
}
