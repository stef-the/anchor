package com.stefthe.anchor.blocking

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Full-screen block overlay added through the accessibility service's own context
 * (TYPE_ACCESSIBILITY_OVERLAY), so no SYSTEM_ALERT_WINDOW permission is needed.
 * Thin view code only: all decisions live in [EndEarlyPrompt] and [BlockingCoordinator].
 * The only ways out are "Go home" and a correct PIN; there is no dismiss path.
 */
internal class OverlayWindow(
    private val context: Context,
    private val goHome: () -> Unit,
) : OverlayHost {
    var onLeave: () -> Unit = {}
    var onTick: () -> Unit = {}

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var root: View? = null
    internal val view: View? get() = root
    private var prompt: EndEarlyPrompt? = null
    private var status: TextView? = null
    private var blockPane: View? = null
    private var pinPane: View? = null

    private val tick =
        object : Runnable {
            override fun run() {
                render(prompt?.refresh())
                onTick()
                if (root != null) handler.postDelayed(this, TICK_MILLIS)
            }
        }

    override fun show(prompt: EndEarlyPrompt) {
        if (root != null) return
        this.prompt = prompt
        val view = build()
        if (runCatching { windowManager.addView(view, params()) }.isFailure) return
        root = view
        handler.postDelayed(tick, TICK_MILLIS)
    }

    override fun hide() {
        handler.removeCallbacks(tick)
        root?.let { runCatching { windowManager.removeView(it) } }
        root = null
        prompt?.reset()
        prompt = null
    }

    private fun params() =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE,
        )

    private fun build(): View {
        val column =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(BACKGROUND)
                setPadding(PADDING, PADDING, PADDING, PADDING)
            }
        column.addView(text(context.getString(R.string.overlay_title), TITLE_SP))
        val statusView = text("", BODY_SP)
        val block = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        block.addView(button(R.string.overlay_go_home) { goHome().also { onLeave() } })
        if (prompt?.plainEnd == true) {
            block.addView(button(R.string.overlay_end_session) { render(prompt?.endSession()) })
        } else {
            block.addView(button(R.string.overlay_end_early) { showPin(true) })
        }
        column.addView(block)
        if (prompt?.plainEnd != true) {
            val pin = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            pin.addView(statusView)
            pin.addView(keypad())
            pin.addView(button(R.string.overlay_back) { showPin(false) })
            pin.visibility = View.GONE
            column.addView(pin)
            pinPane = pin
        }
        status = statusView
        blockPane = block
        if (prompt?.plainEnd == true) pinPane = null
        return column
    }

    private fun keypad(): View {
        val grid = GridLayout(context).apply { columnCount = COLUMNS }
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "<", "0", "OK")
        keys.forEach { key ->
            grid.addView(
                Button(context).apply {
                    text = key
                    setOnClickListener { press(key) }
                },
            )
        }
        return grid
    }

    private fun press(key: String) {
        val p = prompt ?: return
        render(
            when (key) {
                "<" -> p.backspace()
                "OK" -> p.submit()
                else -> p.digit(key.single())
            },
        )
    }

    private fun showPin(visible: Boolean) {
        blockPane?.visibility = if (visible) View.GONE else View.VISIBLE
        pinPane?.visibility = if (visible) View.VISIBLE else View.GONE
        if (!visible) render(prompt?.reset())
    }

    private fun render(view: PromptView?) {
        view ?: return
        val seconds = view.lockedForMillis / MILLIS_PER_SECOND
        val message =
            when {
                view.lockedForMillis > 0 -> context.getString(R.string.overlay_locked, seconds)
                view.message == PromptMessage.Wrong -> context.getString(R.string.overlay_wrong)
                view.message == PromptMessage.TooShort -> context.getString(R.string.overlay_too_short)
                view.message == PromptMessage.NoPinSet -> context.getString(R.string.overlay_no_pin)
                view.message == PromptMessage.LockRequired -> context.getString(R.string.overlay_lock_required)
                else -> ""
            }
        val tries =
            when {
                view.lockedForMillis > 0 -> ""
                view.triesLeft > 0 ->
                    context.resources.getQuantityString(
                        R.plurals.overlay_tries_left,
                        view.triesLeft,
                        view.triesLeft,
                    )
                else -> context.getString(R.string.overlay_last_try)
            }
        val lines = listOf(message, tries).filter { it.isNotEmpty() }
        status?.text = lines.joinToString("\n") + "\n" + "•".repeat(view.dots)
        if (view.ended) onLeave()
    }

    private fun text(
        value: String,
        sp: Float,
    ) = TextView(context).apply {
        text = value
        textSize = sp
        setTextColor(FOREGROUND)
        gravity = Gravity.CENTER
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun button(
        label: Int,
        onClick: () -> Unit,
    ) = Button(context).apply {
        setText(label)
        setOnClickListener { onClick() }
    }

    private companion object {
        const val TICK_MILLIS = 1_000L
        const val MILLIS_PER_SECOND = 1_000L
        const val COLUMNS = 3
        const val PADDING = 48
        const val TITLE_SP = 24f
        const val BODY_SP = 18f
        const val BACKGROUND = 0xFF101418.toInt()
        const val FOREGROUND = 0xFFFFFFFF.toInt()
    }
}
