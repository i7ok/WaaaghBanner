package com.waaagh.battery.cover

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import com.waaagh.battery.BannerController
import com.waaagh.battery.alarm.CoverRingActivity
import com.waaagh.battery.alarm.RingActivity
import com.waaagh.battery.alarm.RingService
import com.waaagh.battery.core.DisplayState
import com.waaagh.battery.core.Mode
import com.waaagh.battery.events.KeepAliveService

/**
 * Shows [CoverActivity] on the cover display when the cover lights up and when
 * a new notification arrives while it is lit. Samsung gives accessibility
 * overlays no token on the cover, but lets activities run there; a system-bound
 * accessibility service may start them from the background. Never wakes the
 * screen; once the user taps the banner away it stays away until the next
 * light-up or notification.
 *
 * (The class name is historical; renaming it would switch the accessibility
 * service off and the user would have to enable it again.)
 */
class CoverOverlayService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var dm: DisplayManager
    private var coverWasOn = false
    private var innerWasOn = false
    private var lastEffect = -1
    private var returns = 0                              // how many more times one alarm may come back to the front

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) {}
        override fun onDisplayRemoved(id: Int) {}
        override fun onDisplayChanged(id: Int) {
            val on = coverLit()
            if (on && !coverWasOn) showBanner("cover lit")
            coverWasOn = on
            // Opened while ringing: the quiet cover notification has no full-screen window, bring the big buttons.
            val inner = innerState() == Display.STATE_ON
            if (inner && !innerWasOn && RingService.isRinging())
                launch(RingActivity::class.java, Display.DEFAULT_DISPLAY, "звонит будильник")
            innerWasOn = inner
        }
    }

    private val stateListener: (DisplayState) -> Unit = { s ->
        if (s.mode == Mode.NOTIFICATION && s.effectId != lastEffect) {
            lastEffect = s.effectId
            // Samsung lights the cover for notifications itself; if it's lit already
            // (or a moment later) the banner comes up red and shaking.
            main.postDelayed({ if (coverLit()) showBanner("notification") }, 150)
        }
    }

    override fun onServiceConnected() {
        instance = this
        BannerController.init(this)
        dm = getSystemService(DisplayManager::class.java)
        dm.registerDisplayListener(displayListener, main)
        coverWasOn = coverLit()
        innerWasOn = innerState() == Display.STATE_ON
        lastEffect = BannerController.state.effectId
        BannerController.addListener(stateListener)
        KeepAliveService.notNeeded(this)
        status = "готова"
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        main.removeCallbacksAndMessages(null)
        BannerController.removeListener(stateListener)
        if (::dm.isInitialized) dm.unregisterDisplayListener(displayListener)
        KeepAliveService.tryStart(this)              // switched off: the other service takes over
        super.onDestroy()
    }

    /** Samsung hides the cover display from getDisplays(); ask for ids directly. */
    private fun findCover(): Display? {
        for (id in 1..8) dm.getDisplay(id)?.let { return it }
        return null
    }

    /** Cover lit and the phone closed (inner screen not on). */
    private fun coverLit(): Boolean {
        val cover = findCover() ?: return false
        return cover.state == Display.STATE_ON &&
            dm.getDisplay(Display.DEFAULT_DISPLAY)?.state != Display.STATE_ON
    }

    private fun showBanner(why: String) {
        if (RingService.isRinging()) { showRing(); return }      // a ringing alarm owns the cover
        if (CoverActivity.visible) return
        val cover = findCover() ?: run { status = "внешний экран не найден"; return }
        launch(CoverActivity::class.java, cover.displayId, "баннер показан ($why)")
    }

    private fun showRing() {
        val cover = findCover() ?: return
        if (RingService.isRinging() && !CoverRingActivity.visible)
            launch(CoverRingActivity::class.java, cover.displayId, "звонит будильник")
    }

    private fun innerState() = dm.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: Display.STATE_UNKNOWN

    /**
     * Is the phone folded? Whichever screen is not off (lit or dozing) tells at once;
     * with both off only the hinge knows.
     */
    private fun askFolded(answer: (Boolean) -> Unit) {
        val cover = findCover()?.state ?: Display.STATE_OFF
        if (innerState() != Display.STATE_OFF) return answer(false)
        if (cover != Display.STATE_OFF) return answer(true)
        val sm = getSystemService(SensorManager::class.java)
        val hinge = sm.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE, true) ?: sm.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)
            ?: return answer(false)
        var asked = true
        lateinit var listener: SensorEventListener
        fun reply(folded: Boolean) {
            if (!asked) return
            asked = false
            sm.unregisterListener(listener)
            answer(folded)
        }
        listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                Log.i(TAG, "hinge ${e.values[0]}")
                reply(e.values[0] < 60)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(listener, hinge, SensorManager.SENSOR_DELAY_FASTEST, main)
        main.postDelayed({ reply(false) }, 500)
    }

    private fun launch(activity: Class<*>, display: Int, done: String) {
        try {
            val opts = ActivityOptions.makeBasic().setLaunchDisplayId(display)
            startActivity(Intent(this, activity)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION), opts.toBundle())
            status = done
            Log.i(TAG, "cover: ${activity.simpleName}")
        } catch (e: Exception) {
            status = "ошибка запуска: ${e.javaClass.simpleName}"
            Log.e(TAG, "cannot launch cover activity", e)
        }
    }

    companion object {
        private const val TAG = "WAAAGH"
        @Volatile private var instance: CoverOverlayService? = null

        /**
         * An alarm started. On a folded phone puts the pulsing banner on the cover; in every other case,
         * and if the cover did not come up, runs [fallback] (the ordinary full-screen notification).
         */
        @JvmStatic fun onRing(fallback: Runnable) {
            val s = instance ?: return fallback.run()
            s.askFolded { folded ->
                if (!folded) return@askFolded fallback.run()
                CoverRingActivity.shown = CoverRingActivity.visible
                s.returns = 3
                s.showRing()
                s.main.postDelayed({ if (!CoverRingActivity.shown) fallback.run() }, 1500)
            }
        }

        /** The pulsing banner has left the cover. If the alarm still rings on the lit cover, puts it back, but never over a call. */
        fun ringCovered() {
            val s = instance ?: return
            s.main.postDelayed({
                val call = s.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL
                if (RingService.isRinging() && !CoverRingActivity.visible && s.coverLit() && !call && s.returns-- > 0) s.showRing()
            }, 700)
        }

        val running: Boolean get() = instance != null
        @Volatile var status = "служба выключена"
    }
}
