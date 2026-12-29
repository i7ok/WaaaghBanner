package com.waaagh.battery.alarm

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextClock
import com.waaagh.battery.R
import com.waaagh.battery.cover.CoverOverlayService

/** The ringing alarm. Must not touch BannerController: it can run before the first unlock. */
open class RingActivity : Activity() {
    private val close = Runnable { finishAndRemoveTask() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        RingService.onStop.add(close)
    }

    /** Back must not hide a ringing alarm. */
    @Deprecated("Deprecated in Java") override fun onBackPressed() {}

    override fun onStart() {
        super.onStart()
        if (!RingService.isRinging()) { finishAndRemoveTask(); return }
        draw()
    }

    /** Another alarm took over while this window was open. */
    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        if (RingService.isRinging()) draw()
    }

    private fun draw() {
        setContentView(content(Store.find(Store.load(this), RingService.ringingId)?.label.orEmpty()))
    }

    private val timer get() = RingService.ringingId == Alarm.TIMER
    protected fun snooze() = Ork.button(this, "ЕЩЁ ${RingService.SNOOZE_MIN} МИНУТ, БОСС", Ork.IRON, 23f) { RingService.send(this, "SNOOZE") }
    protected fun stop() = Ork.button(this, if (timer) "ЗАТКНИСЬ!" else "ЗАТКНИСЬ, ВСТАЛ!", Ork.RED, 23f) { RingService.send(this, "DISMISS") }
    protected fun clock(sp: Float) = TextClock(this).apply {
        format24Hour = "HH:mm"; format12Hour = "HH:mm"
        textSize = sp; setTextColor(Ork.BONE); typeface = Ork.FONT; gravity = Gravity.CENTER
    }

    /** The countdown goes on below zero until somebody stops it. */
    private fun overtime(sp: Float) = Ork.shout(this, "", sp).apply {
        gravity = Gravity.CENTER; maxLines = 1; fontFeatureSettings = "tnum"
        val end = Timer.over(context)
        val step = object : Runnable {
            override fun run() {
                val left = end - System.currentTimeMillis()
                text = Timer.text(left)
                postDelayed(this, Timer.tick(left))
            }
        }
        addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = step.run()
            override fun onViewDetachedFromWindow(v: View) { removeCallbacks(step) }
        })
    }

    /** Grows and shrinks for as long as the alarm rings. */
    protected fun pulse(v: View) {
        ObjectAnimator.ofPropertyValuesHolder(v,
            PropertyValuesHolder.ofFloat(View.SCALE_X, .72f, 1f), PropertyValuesHolder.ofFloat(View.SCALE_Y, .72f, 1f)).apply {
            duration = 420; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE; start()
        }
    }

    protected open fun content(label: String): View = Ork.column(this).apply {
        gravity = Gravity.BOTTOM
        val p = Ork.dp(context, 18)
        setPadding(p, p, p, Ork.dp(context, 32))
        val banner = ImageView(context).apply {
            setImageResource(R.drawable.waaagh_full)
            adjustViewBounds = true
            contentDescription = "WAAAGH!"
        }
        addView(banner, Ork.lp(context))
        pulse(banner)
        addView(if (timer) overtime(92f) else clock(92f), Ork.lp(context, top = 12))
        addView(Ork.shout(context, label.ifEmpty { SHOUTS.random() }, 24f, Ork.YELLOW).apply { gravity = Gravity.CENTER }, Ork.lp(context, top = 8))
        if (!timer) addView(snooze().apply { minHeight = Ork.dp(context, 96) }, Ork.lp(context, top = 36))
        addView(stop().apply { minHeight = Ork.dp(context, 96) }, Ork.lp(context, top = if (timer) 36 else 14))
    }

    override fun onDestroy() {
        RingService.onStop.remove(close)
        super.onDestroy()
    }

    private companion object {
        val SHOUTS = listOf(
            "ПАДЪЁМ, БОЙЗЫ! ДРАКА САМА СЕБЯ НЕ НАЧНЁТ!",
            "ХАРЭ ДРЫХНУТЬ! ЮДИШКИ УЖЕ ВСТАЛИ!",
            "ВСТАВАЙ, А ТО ГРОТЫ ЗАВТРАК СОЖРУТ!",
            "КТО ВСТАЛ ПЕРВЫЙ, ТОТ И НОБ!",
            "ОРКИ НЕ ПРОСЫПАЮТ! ОРКИ НАЧИНАЮТ ВАААГХ!",
        )
    }
}

/** The folded phone: nothing but the pulsing WAAAGH!, a tap on it stops the alarm. */
class CoverRingActivity : RingActivity() {
    private var shownAt = 0L

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setTurnScreenOn(true)
    }

    override fun onStart() {
        super.onStart()
        if (display?.displayId == Display.DEFAULT_DISPLAY) { finishAndRemoveTask(); return }
        visible = RingService.isRinging()
        if (visible) shown = true
        window.decorView.windowInsetsController?.hide(WindowInsets.Type.systemBars())
        shownAt = SystemClock.uptimeMillis()
    }

    override fun onStop() {
        visible = false
        super.onStop()
        if (!isFinishing) finishAndRemoveTask()      // the service brings it back when the cover lights up
        CoverOverlayService.ringCovered()            // or at once, if another app (the camera) got in front
    }

    override fun content(label: String): View = FrameLayout(this).apply {
        val p = Ork.dp(context, 8)
        setPadding(p, p, p, p)
        contentDescription = "Выключить будильник"
        // a short guard: the touch that woke the screen must not stop the alarm
        setOnClickListener { if (SystemClock.uptimeMillis() - shownAt > 350) RingService.send(context, "DISMISS") }
        val banner = ImageView(context).apply { setImageResource(R.drawable.waaagh_full) }
        addView(banner, FrameLayout.LayoutParams(-1, -1))
        pulse(banner)
    }

    companion object {
        @Volatile var visible = false
            private set
        /** Has it been on the cover since this was last set to false? */
        @Volatile var shown = false
    }
}
