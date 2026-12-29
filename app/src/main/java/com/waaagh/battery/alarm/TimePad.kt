package com.waaagh.battery.alarm

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** Endless wheel arithmetic. No Android here, so it is unit-tested. */
object WheelMath {
    fun wrap(i: Int, count: Int) = Math.floorMod(i, count)

    /** Where a wheel let go at [pos] with [speed] rows per second comes to rest: always on a whole row. */
    fun rest(pos: Float, speed: Float) = (pos + (speed * .22f).coerceIn(-40f, 40f)).roundToInt()
}

/** A column of numbers to flick up and down, like in the system clock. */
internal class Wheel(c: Context, private val count: Int, start: Int, private val name: String) : View(c) {
    private val row = Ork.dp(c, 54).toFloat()
    private val slop = ViewConfiguration.get(c).scaledTouchSlop
    private val big = 46 * c.resources.displayMetrics.scaledDensity
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ork.FONT; textAlign = Paint.Align.CENTER }
    private val line = Paint().apply { color = Ork.LIME; strokeWidth = Ork.dp(c, 2).toFloat() }
    private var pos = start.toFloat()
    private var target = start                          // where it is or will stop
    private var spin: ValueAnimator? = null
    private var tracker: VelocityTracker? = null
    private var downY = 0f
    private var lastY = 0f
    private var dragging = false

    /** The number under the lines; while the wheel still turns, the one it will stop at. */
    val value: Int get() = WheelMath.wrap(target, count)

    init { contentDescription = name; isFocusable = true; say() }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (row * 4.4f).toInt())

    override fun onDraw(cv: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val first = floor(pos).toInt() - 2
        for (i in first..first + 5) {
            val dy = (i - pos) * row
            val near = (1 - abs(dy) / row).coerceIn(0f, 1f)          // 1 = in the middle
            val seen = (1 - abs(dy) / (row * 2.4f)).coerceIn(0f, 1f)
            text.textSize = big * (.66f + .34f * near)
            text.color = if (near > .5f) Ork.BONE else Ork.DIM
            text.alpha = (255 * (seen * .8f + near * .2f)).toInt().coerceIn(0, 255)
            cv.drawText("%02d".format(WheelMath.wrap(i, count)), cx, cy + dy - (text.ascent() + text.descent()) / 2, text)
        }
        val half = Ork.dp(context, 44)
        for (y in floatArrayOf(cy - row / 2, cy + row / 2)) cv.drawLine(cx - half, y, cx + half, y, line)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)      // the sheet around must not scroll instead
                dragging = spin?.isRunning == true                   // a touch on a turning wheel only stops it
                spin?.cancel()
                tracker = VelocityTracker.obtain()
                downY = e.y; lastY = e.y
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(e.y - downY) > slop) { dragging = true; lastY = e.y }
                if (dragging) { moveTo(pos - (e.y - lastY) / row); target = pos.roundToInt(); lastY = e.y }
            }
            MotionEvent.ACTION_UP -> {
                tracker?.addMovement(e)
                if (dragging) {
                    tracker?.computeCurrentVelocity(1000)
                    spinTo(WheelMath.rest(pos, -(tracker?.yVelocity ?: 0f) / row))
                } else {
                    performClick()
                    spinTo(pos.roundToInt() + ((e.y - height / 2f) / row).roundToInt())      // tap on a neighbour
                }
            }
            MotionEvent.ACTION_CANCEL -> spinTo(pos.roundToInt())
        }
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) { tracker?.recycle(); tracker = null }
        else tracker?.addMovement(e)
        return true
    }

    /** Turns to [v] the short way. */
    fun show(v: Int) {
        val d = WheelMath.wrap(v - target, count)
        spinTo(target + if (d > count / 2) d - count else d)
    }

    private fun moveTo(p: Float) {
        if (p.roundToInt() != pos.roundToInt()) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        pos = p
        invalidate()
    }

    private fun spinTo(t: Int) {
        target = t
        say()
        spin?.cancel()
        spin = ValueAnimator.ofFloat(pos, t.toFloat()).apply {
            duration = (180 + abs(t - pos) * 45).toLong().coerceAtMost(1100)
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener { moveTo(it.animatedValue as Float) }
            start()
        }
    }

    private fun say() { stateDescription = value.toString() }

    override fun onDetachedFromWindow() { spin?.cancel(); super.onDetachedFromWindow() }

    override fun onInitializeAccessibilityNodeInfo(i: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(i)
        i.className = "android.widget.NumberPicker"
        i.isScrollable = true
        i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean {
        when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> spinTo(target + 1)
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> spinTo(target - 1)
            else -> return super.performAccessibilityAction(action, args)
        }
        return true
    }
}

/** A steel sheet growing from the bottom edge. */
internal fun bottomSheet(c: Context, fill: LinearLayout.(Dialog) -> Unit): Dialog {
    val dialog = Dialog(c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
    val col = Ork.column(c)
    val pad = Ork.dp(c, 20)
    col.setPadding(pad, pad, pad, pad)
    col.background = Sheet(c, Look.CARD)
    col.fill(dialog)
    dialog.setContentView(ScrollView(c).apply { isVerticalScrollBarEnabled = false; addView(col) })
    dialog.window!!.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setGravity(Gravity.BOTTOM)
        setLayout(-1, -2)
        setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN)
    }
    dialog.show()
    return dialog
}

/** Hours and minutes on two wheels. [extra] goes between the wheels and the buttons. */
internal fun timeSheet(c: Context, minutes: Int, extra: List<View>, delete: (() -> Unit)?, done: (Int) -> Unit) {
    bottomSheet(c) { dialog ->
        val hours = Wheel(c, 24, minutes / 60, "Часы")
        val mins = Wheel(c, 60, minutes % 60, "Минуты")
        addView(Ork.row(c).apply {
            gravity = Gravity.CENTER
            addView(hours, LinearLayout.LayoutParams(Ork.dp(c, 116), -2))
            addView(Ork.shout(c, ":", 46f), Ork.lp(c, -2))
            addView(mins, LinearLayout.LayoutParams(Ork.dp(c, 116), -2))
        })
        extra.forEach { addView(it, Ork.lp(c, top = 12)) }
        if (delete != null) addView(Ork.key(c, "СЛОМАТЬ БУДИЛУ") { dialog.dismiss(); delete() }, Ork.lp(c, top = 12))
        addView(Ork.row(c).apply {
            addView(Ork.button(c, "НЕ НАДА", Ork.IRON, 20f) { dialog.dismiss() }, Ork.lp(c, 0, 1f))
            addView(Ork.button(c, "ГАТОВА!", Ork.GREEN, 20f) { dialog.dismiss(); done(hours.value * 60 + mins.value) }, Ork.lp(c, 0, 1f, left = 8))
        }, Ork.lp(c, top = 12))
    }
}
