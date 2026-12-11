package com.shieldlock.app

import android.animation.ObjectAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

/** Rounded PIN keypad with dot indicators. Auto-submits when [length] digits are entered. */
class PinPadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    var onComplete: ((String) -> Unit)? = null
    var onBiometric: (() -> Unit)? = null

    var length: Int = 6
        set(value) {
            field = value
            buildDots()
            reset()
        }

    var showBiometric: Boolean = false
        set(value) {
            field = value
            bioKey.visibility = if (value) VISIBLE else INVISIBLE
        }

    var inputEnabled: Boolean = true

    private val entered = StringBuilder()
    private val dotsRow = LinearLayout(context)
    private val dotViews = mutableListOf<View>()
    private val bioKey: ImageView = iconKey(R.drawable.ic_fingerprint)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL

        dotsRow.orientation = HORIZONTAL
        dotsRow.gravity = Gravity.CENTER
        addView(dotsRow, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(20)).apply {
            topMargin = context.dp(4)
            bottomMargin = context.dp(32)
        })
        buildDots()

        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
        for (r in rows) {
            val row = newRow()
            for (d in r) row.addView(digitKey(d), keyParams())
            addView(row)
        }
        val last = newRow()
        last.addView(bioKey, keyParams())
        last.addView(digitKey("0"), keyParams())
        val back = iconKey(R.drawable.ic_backspace)
        back.setOnClickListener { backspace() }
        back.setOnLongClickListener { reset(); true }
        last.addView(back, keyParams())
        addView(last)
        bioKey.visibility = INVISIBLE
        bioKey.setOnClickListener { if (inputEnabled) onBiometric?.invoke() }
    }

    private fun color(id: Int) = ContextCompat.getColor(context, id)

    private fun newRow() = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
    }

    private fun keyParams() = LayoutParams(context.dp(76), context.dp(76)).apply {
        setMargins(context.dp(9), context.dp(7), context.dp(9), context.dp(7))
    }

    private fun ripple(filled: Boolean): Drawable {
        val fillShape = GradientDrawable().apply {
            this.shape = GradientDrawable.OVAL
            setColor(if (filled) color(R.color.key_bg) else Color.TRANSPARENT)
        }
        val mask = GradientDrawable().apply {
            this.shape = GradientDrawable.OVAL
            setColor(Color.WHITE)
        }
        return RippleDrawable(ColorStateList.valueOf(color(R.color.key_ripple)), fillShape, mask)
    }

    private fun digitKey(d: String): TextView {
        val t = TextView(context)
        t.text = d
        t.gravity = Gravity.CENTER
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
        t.setTextColor(color(R.color.text))
        t.background = ripple(true)
        t.isClickable = true
        t.isFocusable = true
        t.setOnClickListener { press(d) }
        return t
    }

    private fun iconKey(res: Int): ImageView {
        val v = ImageView(context)
        v.setImageResource(res)
        v.scaleType = ImageView.ScaleType.CENTER
        v.setPadding(context.dp(22), context.dp(22), context.dp(22), context.dp(22))
        v.scaleType = ImageView.ScaleType.FIT_CENTER
        v.background = ripple(false)
        v.isClickable = true
        v.isFocusable = true
        return v
    }

    private fun buildDots() {
        dotsRow.removeAllViews()
        dotViews.clear()
        for (i in 0 until length) {
            val v = View(context)
            val lp = LayoutParams(context.dp(14), context.dp(14))
            lp.setMargins(context.dp(7), 0, context.dp(7), 0)
            dotsRow.addView(v, lp)
            dotViews.add(v)
        }
        refreshDots(false)
    }

    private fun refreshDots(animate: Boolean) {
        for ((i, v) in dotViews.withIndex()) {
            val filled = i < entered.length
            val bg = GradientDrawable()
            bg.shape = GradientDrawable.OVAL
            bg.setColor(if (filled) color(R.color.primary) else color(R.color.dot_off))
            v.background = bg
            if (animate && filled && i == entered.length - 1) {
                v.scaleX = 0.5f
                v.scaleY = 0.5f
                v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
            } else {
                v.scaleX = 1f
                v.scaleY = 1f
            }
        }
    }

    private fun press(d: String) {
        if (!inputEnabled || entered.length >= length) return
        entered.append(d)
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        refreshDots(true)
        if (entered.length == length) {
            val pin = entered.toString()
            inputEnabled = false
            postDelayed({ onComplete?.invoke(pin) }, 140)
        }
    }

    private fun backspace() {
        if (!inputEnabled || entered.isEmpty()) return
        entered.deleteCharAt(entered.length - 1)
        refreshDots(false)
    }

    /** Clears the entered digits and re-enables input. */
    fun reset() {
        entered.setLength(0)
        inputEnabled = true
        refreshDots(false)
    }

    /** Shakes the dots, buzzes, and resets. */
    fun error() {
        performHapticFeedback(HapticFeedbackConstants.REJECT)
        ObjectAnimator.ofFloat(dotsRow, "translationX", 0f, -26f, 26f, -18f, 18f, -9f, 9f, 0f)
            .setDuration(380).start()
        postDelayed({ reset() }, 380)
    }
}
