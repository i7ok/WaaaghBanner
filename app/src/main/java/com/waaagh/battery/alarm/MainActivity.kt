package com.waaagh.battery.alarm

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.waaagh.battery.BannerController
import com.waaagh.battery.R
import com.waaagh.battery.core.DisplayState
import com.waaagh.battery.events.KeepAliveService
import com.waaagh.battery.ui.BannerView
import com.waaagh.battery.ui.TestActivity
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread

/** Alarms, sleep mode and settings. Everything you press grows up from the bottom edge. */
class MainActivity : Activity() {
    private enum class Tab(val title: String, val icon: Int) {
        ALARMS("БУДИЛЫ", R.drawable.ui_icon_alarm),
        SLEEP("ДРЫХ", R.drawable.ui_icon_sleep),
        TIMER("ТИКАЛКА", R.drawable.ui_icon_timer),
        SETTINGS("НАСТРОЙКИ", R.drawable.ui_icon_settings),
    }

    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (tab != Tab.TIMER) render()               // that one has its own clock, and its wheels may be turning
            handler.postDelayed(this, 30_000)
        }
    }
    private val countdown = object : Runnable {
        override fun run() {
            if (tab != Tab.TIMER) return
            val end = Timer.end(this@MainActivity)
            val over = Timer.over(this@MainActivity)
            if (end != shownEnd || over != shownOver || Timer.paused(this@MainActivity) != shownPaused) { render(); return }   // changed from the shade, or rang
            if (end == 0L && over == 0L) { handler.postDelayed(this, 500); return }
            val left = maxOf(end, over) - System.currentTimeMillis()
            digits?.text = Timer.text(left)
            handler.postDelayed(this, Timer.tick(left))      // exactly when the next second begins
        }
    }
    private var digits: TextView? = null
    private var shownEnd = 0L
    private var shownPaused = 0L
    private var shownOver = 0L
    private var wheels: List<Wheel>? = null              // hours, minutes, seconds
    private val bannerListener: (DisplayState) -> Unit = { s ->
        banner.show(BannerController.renderer.base, BannerController.renderer.renderLetters(s.spec), s)
    }
    private lateinit var banner: BannerView
    private lateinit var title: TextView
    private lateinit var scroll: ScrollView
    private lateinit var root: LinearLayout
    private lateinit var bottom: LinearLayout
    private lateinit var tabs: LinearLayout
    private var tab = Tab.ALARMS
    private var pendingSound: Uri? = null
    private val prefs get() = Store.prefs(this)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        BannerController.init(this)
        KeepAliveService.tryStart(this)
        val p = Ork.dp(this, 16)
        val all = Ork.column(this)
        banner = BannerView(this)
        all.addView(banner, LinearLayout.LayoutParams(Ork.dp(this, 230), -2).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = p })
        title = Ork.shout(this, "", 25f, Ork.YELLOW).apply { gravity = Gravity.CENTER; setPadding(p, Ork.dp(context, 8), p, Ork.dp(context, 8)) }
        all.addView(title)
        root = Ork.column(this).apply { gravity = Gravity.BOTTOM; setPadding(p, 0, p, 0) }
        scroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false; isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(Ork.dp(context, 28)); addView(root) }
        all.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        bottom = Ork.column(this).apply { setPadding(p, 0, p, 0) }
        all.addView(bottom)
        all.addView(View(this).apply { background = Checks(context) }, LinearLayout.LayoutParams(-1, Ork.dp(this, 14)).apply { topMargin = Ork.dp(this@MainActivity, 12) })
        tabs = Ork.row(this).apply { setPadding(p, Ork.dp(context, 8), p, Ork.dp(context, 8)) }
        all.addView(tabs)
        setContentView(all)
        if (b == null) openTab(intent)
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        openTab(i)
    }

    /** The countdown in the shade leads to its own tab. */
    private fun openTab(i: Intent) { if (i.getBooleanExtra("timer", false)) tab = Tab.TIMER }

    override fun onResume() {
        super.onResume()
        Scheduler.sync(this)
        Sleep.sync(this)
        if (Sleep.active(this)) Sleep.dndOn(this)       // access may have just been granted
        BannerController.addListener(bannerListener)
        render()
        handler.postDelayed(tick, 30_000)
        toBottom()
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        handler.removeCallbacks(countdown)
        BannerController.removeListener(bannerListener)
        super.onPause()
    }

    private fun toBottom() { scroll.post { scroll.scrollTo(0, root.height) } }

    // ---- drawing -----------------------------------------------------------
    private fun render() {
        root.removeAllViews(); bottom.removeAllViews(); tabs.removeAllViews()
        for (t in Tab.entries) {
            val here = t == tab
            tabs.addView(Ork.key(this, t.title, if (here) Look.GREEN else Look.IRON, 12.5f) { tab = t; render(); toBottom() }.apply {
                isSelected = here
                setPadding(0, Ork.dp(context, 8), 0, Ork.dp(context, 8))
                val icon = context.getDrawable(t.icon)!!.mutate()
                icon.setBounds(0, 0, Ork.dp(context, 34), Ork.dp(context, 34))
                icon.alpha = if (here) 255 else 150
                setCompoundDrawables(null, icon, null, null)
                maxLines = 1
                compoundDrawablePadding = Ork.dp(context, 4)
                if (!here) setTextColor(Ork.DIM)
            }, Ork.lp(this, 0, 1f, left = if (t == Tab.ALARMS) 0 else 8))
        }
        when (tab) {
            Tab.ALARMS -> alarms()
            Tab.SLEEP -> sleep()
            Tab.TIMER -> timer()
            Tab.SETTINGS -> settings()
        }
    }

    private fun alarms() {
        val list = Store.load(this).filter { it.id < Alarm.WAKE }   // the soonest first; the others live on their own tabs
        val next = list.firstOrNull()?.nextRing() ?: Long.MAX_VALUE
        title.text = if (next != Long.MAX_VALUE) "ДО ПАДЪЁМА " + span(next - System.currentTimeMillis()) else "ТИШИНА! БУДИЛ НЕТ!"
        for (a in list.asReversed()) alarmCard(a)        // so the soonest is under the thumb
        permissions()
        bottom.addView(Ork.button(this, "ЕЩЁ БУДИЛУ!", Ork.RED) { edit(null) }, Ork.lp(this, top = 12))
    }

    private fun sleep() {
        val active = Sleep.active(this)
        title.text = if (active) "ДРЫХНЕМ ДО " + Notes.time(Sleep.until(this)) else "БОЙЗЫ НЕ СПЯТ!"
        val start = Sleep.start(this); val end = Sleep.end(this)
        val c = Ork.card(this)
        c.addView(switchRow("ПА БУДИЛЕ", Sleep.wakeOn(this)) { on ->        // rings when sleep mode ends
            prefs.edit().putBoolean("sleepAlarm", on).commit()
            Sleep.sync(this)
        })
        c.addView(View(this).apply { setBackgroundColor(Look.CARD.edge) }, Ork.lp(this, top = 8).apply { height = Ork.dp(this@MainActivity, 1); bottomMargin = Ork.dp(this@MainActivity, 8) })
        c.addView(switchRow("ПА РАСПИСАНИЮ", Sleep.enabled(this)) { on ->
            prefs.edit().putBoolean("sleepOn", on).putLong("skipUntil", 0).commit()
            Sleep.sync(this); render()
        })
        c.addView(Ork.note(this, "В эти часы гроты молчат («Не беспокоить»). Орут тока будилы."), Ork.lp(this, top = 2))
        c.addView(Ork.row(this).apply {
            addView(Ork.key(context, "С " + hm(start)) { timeSheet(context, start, emptyList(), null) { setSleep("sleepStart", it) } }, Ork.lp(context, 0, 1f))
            addView(Ork.key(context, "ДО " + hm(end)) { timeSheet(context, end, emptyList(), null) { setSleep("sleepEnd", it) } }, Ork.lp(context, 0, 1f, left = 8))
        }, Ork.lp(this, top = 12))
        c.addView(Ork.days(this, Sleep.days(this)) { setSleep("sleepDays", it) }, Ork.lp(this, top = 10))
        val callers = Sleep.callers(this)                // the list itself lives in the phone's settings
        c.addView(Ork.key(this, "КТО ДАЗВОНИЦА" + when (callers) { -1 -> ""; 0 -> ": НИКТО"; else -> ": $callers" }) {
            startActivity(Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS))
        }, Ork.lp(this, top = 10))
        root.addView(c, Ork.lp(this, top = 12))
        permissions()
        if (!getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted)
            fix("Босс, дай доступ к «Не беспокоить», а то гроты орут всю ночь!") { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        bottom.addView(Ork.button(this, if (active) "ХАРЭ ДРЫХНУТЬ!" else "ВСЕМ ДРЫХНУТЬ!", Ork.RED) {
            if (active) Sleep.stopNow(this) else Sleep.startNow(this)
            render()
        }, Ork.lp(this, top = 12))
    }

    private fun timer() {
        val end = Timer.end(this); val paused = Timer.paused(this)
        val over = Timer.over(this)
        shownEnd = end; shownPaused = paused; shownOver = over
        val c = Ork.card(this)
        if (end == 0L && paused == 0L && over == 0L) {
            title.text = "КАДА РВАНЁТ?"
            digits = null
            val last = Timer.length(this)
            val set = wheels?.map { it.value } ?: listOf(last / 3600, last / 60 % 60, last % 60)
            val w = listOf(Wheel(this, 24, set[0], "Часы"), Wheel(this, 60, set[1], "Минуты"), Wheel(this, 60, set[2], "Секунды"))
            wheels = w
            val gap = Ork.dp(this, 12)                   // the same for ":" and for the space between the names
            c.addView(Ork.row(this).apply {
                listOf("ЧАСЫ", "МИНУТЫ", "СЕКУНДЫ").forEachIndexed { i, s ->
                    if (i > 0) addView(View(context), LinearLayout.LayoutParams(gap, 1))
                    addView(Ork.shout(context, s, 14f, Ork.DIM).apply { gravity = Gravity.CENTER }, Ork.lp(context, 0, 1f))
                }
            }, Ork.lp(this).apply { bottomMargin = Ork.dp(this@MainActivity, 8) })
            c.addView(Ork.row(this).apply {
                w.forEachIndexed { i, v ->
                    if (i > 0) addView(Ork.shout(context, ":", 40f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(gap, -2))
                    addView(v, Ork.lp(context, 0, 1f))
                }
            })
            c.addView(Ork.row(this).apply {
                listOf(1, 3, 5, 10, 30).forEachIndexed { i, m ->
                    addView(Ork.key(context, "$m") { w[0].show(0); w[1].show(m); w[2].show(0) }.apply {
                        contentDescription = "$m мин"
                    }, Ork.lp(context, 0, 1f, left = if (i == 0) 0 else 6))
                }
            }, Ork.lp(this, top = 12))
            c.addView(Ork.note(this, "Минуты па-быстрому").apply { gravity = Gravity.CENTER }, Ork.lp(this, top = 6))
            bottom.addView(Ork.button(this, "ТИКАЙ!", Ork.RED) {
                val s = w[0].value * 3600 + w[1].value * 60 + w[2].value
                if (s == 0) Toast.makeText(this, "Накрути время, босс!", Toast.LENGTH_SHORT).show()
                else { Timer.start(this, s); wheels = null; render() }
            }, Ork.lp(this, top = 12))
        } else if (over > 0) {                           // went off, nobody has stopped it: counts on below zero
            title.text = "РВАНУЛО!"
            digits = Ork.shout(this, Timer.text(over - System.currentTimeMillis()), 72f, Ork.YELLOW).apply {
                gravity = Gravity.CENTER; maxLines = 1; fontFeatureSettings = "tnum"
            }
            c.addView(digits, Ork.lp(this, top = 12))
            c.addView(Ork.note(this, "Рвануло в " + Notes.time(over)).apply { gravity = Gravity.CENTER }, Ork.lp(this, top = 6))
            bottom.addView(Ork.button(this, "ЗАТКНИСЬ!", Ork.RED) { Timer.stop(this); render() }, Ork.lp(this, top = 12))
        } else {
            title.text = if (end > 0) "ТИКАЕТ! ЩАС РВАНЁТ!" else "ТИКАЛКА ЖДЁТ!"
            val left = if (end > 0) end - System.currentTimeMillis() else paused
            digits = Ork.shout(this, Timer.text(left), 72f, if (end > 0) Ork.BONE else Ork.DIM).apply {
                gravity = Gravity.CENTER; maxLines = 1; fontFeatureSettings = "tnum"
            }
            c.addView(digits, Ork.lp(this, top = 12))
            c.addView(Ork.note(this, if (end > 0) "Рванёт в " + Notes.time(end) else "На паузе").apply { gravity = Gravity.CENTER }, Ork.lp(this, top = 6))
            c.addView(Ork.row(this).apply {
                addView(Ork.key(context, "+1 МИНУТА") { Timer.addMinute(context); render() }, Ork.lp(context, 0, 1f))
                addView(if (end > 0) Ork.key(context, "ПАГОДИ") { Timer.pause(context); render() }
                    else Ork.key(context, "ДАЛЬШЕ", Look.GREEN) { Timer.resume(context); render() }, Ork.lp(context, 0, 1f, left = 8))
            }, Ork.lp(this, top = 20))
            bottom.addView(Ork.button(this, "СЛОМАТЬ ТИКАЛКУ!", Ork.RED) { Timer.stop(this); render() }, Ork.lp(this, top = 12))
        }
        root.addView(c, Ork.lp(this, top = 12))
        permissions()
        handler.removeCallbacks(countdown)
        handler.post(countdown)
    }

    private fun settings() {
        title.text = "НАСТРОЙКИ МЕКА"
        val inside = Ork.card(this)
        inside.addView(Ork.shout(this, "БАННЕР ВАААГХ", 18f))
        inside.addView(Ork.note(this, "Заряд, виджет, внешний экран и доступы."), Ork.lp(this, top = 2))
        inside.addView(Ork.key(this, "ПАКАПАЦА В ПОТРОХАХ") { startActivity(Intent(this, TestActivity::class.java)) }, Ork.lp(this, top = 10))
        root.addView(inside, Ork.lp(this, top = 12))

        val toggles = Ork.card(this)
        val can = Sleep.canGray(this)
        toggles.addView(switchRow("ЧЁРНО-БЕЛЫЕ ГЛЯДЕЛКИ", can && Sleep.grayWanted(this), can) { on ->
            prefs.edit().putBoolean("sleepGray", on).commit()
            Sleep.gray(this)
        })
        toggles.addView(Ork.note(this, if (can) "Пака дрыхнем, экран без цвета." else "Нужно один раз выдать разрешение с компьютера."), Ork.lp(this, top = 2))
        toggles.addView(View(this).apply { setBackgroundColor(Look.CARD.edge) }, Ork.lp(this, top = 12).apply { height = Ork.dp(this@MainActivity, 1) })
        toggles.addView(switchRow("ТРЯСУЧКА", prefs.getBoolean("vibrate", true)) { prefs.edit().putBoolean("vibrate", it).commit() }, Ork.lp(this, top = 8))
        toggles.addView(Ork.note(this, "Вибрация, када орёт будила."), Ork.lp(this, top = 2))
        root.addView(toggles, Ork.lp(this, top = 12))

        val sound = Ork.card(this)
        sound.addView(Ork.shout(this, "ОРАЛО", 18f))
        sound.addView(Ork.note(this, "Мелодия: " + if (Store.soundFile(this).exists()) prefs.getString("soundName", "своя") else "системная"), Ork.lp(this, top = 2))
        sound.addView(Ork.key(this, "ВЫБРАТЬ ОРАЛО") { pickSound() }, Ork.lp(this, top = 10))
        val volume = prefs.getInt("volume", 80)
        fun loud(n: Int) = "ГРОМКОСТЬ ОРА: $n%" + if (n == 100) " — МАЛА ДАКИ НЕ БЫВАЕТ!" else ""
        val label = Ork.shout(this, loud(volume), 16f)
        sound.addView(label, Ork.lp(this, top = 14))
        sound.addView(SeekBar(this).apply {
            contentDescription = "Громкость будильника"
            min = 20; max = 100; progress = volume
            progressTintList = ColorStateList.valueOf(Ork.LIME)
            thumbTintList = ColorStateList.valueOf(Ork.BONE)
            minimumHeight = Ork.dp(context, 48)
            setPadding(Ork.dp(context, 8), 0, Ork.dp(context, 8), 0)     // the line starts where the text does
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, n: Int, user: Boolean) { label.text = loud(n) }
                override fun onStartTrackingTouch(s: SeekBar) { handler.removeCallbacks(tick) }
                override fun onStopTrackingTouch(s: SeekBar) {
                    prefs.edit().putInt("volume", s.progress).commit()
                    handler.postDelayed(tick, 30_000)
                }
            })
        }, Ork.lp(this, top = 4))
        root.addView(sound, Ork.lp(this, top = 12))
    }

    private fun switchRow(name: String, on: Boolean, usable: Boolean = true, changed: (Boolean) -> Unit) = Ork.row(this).apply {
        addView(Ork.shout(context, name, 18f), Ork.lp(context, 0, 1f))
        addView(Ork.toggle(context, name, on, changed).apply { isEnabled = usable })
    }

    private fun alarmCard(a: Alarm) {
        val c = Ork.card(this)
        c.setOnClickListener { edit(a) }
        val on = a.enabled || a.snoozeAt > 0
        val time = hm(a.hour * 60 + a.minute)
        c.addView(Ork.row(this).apply {
            addView(Ork.shout(context, time, 48f, if (on) Ork.BONE else 0xFF85786A.toInt()), Ork.lp(context, 0, 1f))
            addView(Ork.toggle(context, "Будильник $time", on) { a.enabled = it; put(a) })
        })
        c.addView(Ork.note(this, if (a.snoozeAt > 0) "Грот разбудит в " + Notes.time(a.snoozeAt)
            else Alarm.daysText(a.days) + if (a.label.isEmpty()) "" else " · " + a.label))
        root.addView(c, Ork.lp(this, top = 12))
    }

    private fun permissions() {
        val nm = getSystemService(NotificationManager::class.java)
        val self = Uri.parse("package:$packageName")
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            fix("Без уведомлений будила не вылезет на экран!") { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_POST) }
        if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent())
            fix("Дай будиле орать поверх блокировки!") { startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, self)) }
        if (!getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName))
            fix("Экономия батареи усыпит будилу! Запрети!") { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, self)) }
    }

    private fun fix(why: String, run: () -> Unit) {
        val c = Ork.card(this)
        c.addView(Ork.note(this, why).apply { setTextColor(Ork.BONE) })
        c.addView(Ork.key(this, "РАЗРЕШИТЬ", Look.GREEN) { run() }, Ork.lp(this, top = 10))
        root.addView(c, Ork.lp(this, top = 12))
    }

    // ---- changes -----------------------------------------------------------
    private fun setSleep(key: String, v: Int) {
        prefs.edit().putInt(key, v).commit()
        Sleep.sync(this)
        render()
    }

    /** Saves a new or changed alarm and books it from scratch. */
    private fun put(a: Alarm) {
        val list = Store.load(this)
        list.removeIf { it.id == a.id }
        a.at = 0; a.snoozeAt = 0; a.autoSnoozes = 0
        list.add(a)
        Store.save(this, list)
        Scheduler.sync(this)
        render()
        toBottom()
    }

    private fun edit(old: Alarm?) {
        val a = old ?: Alarm()
        var days = a.days
        val label = EditText(this).apply {
            hint = "Как звать будилу"
            setSingleLine()
            setText(a.label)
            setTextColor(Ork.BONE); setHintTextColor(Ork.DIM)
            textSize = 17f
            background = Sheet(context, Look.IRON)
            setPadding(Ork.dp(context, 14), 0, Ork.dp(context, 14), 0)
            minHeight = Ork.dp(context, 48)
        }
        val delete = old?.let { { Scheduler.remove(this, a.id); render() } }
        timeSheet(this, a.hour * 60 + a.minute, listOf(label, Ork.days(this, days) { days = it }), delete) { time ->
            if (a.id == 0) {
                a.id = prefs.getInt("nextId", 1)
                prefs.edit().putInt("nextId", a.id + 1).commit()
            }
            a.hour = time / 60; a.minute = time % 60; a.days = days
            a.label = label.text.toString().trim(); a.enabled = true
            put(a)
        }
    }

    // ---- alarm sound -------------------------------------------------------
    private fun pickSound() {
        val now = prefs.getString("sound", null)?.let(Uri::parse)
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, now), REQ_SOUND)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        if (code != REQ_SOUND || result != RESULT_OK) return
        copySound(data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) ?: return)
    }

    /** Keeps our own copy: the original may be deleted, or unreadable before the first unlock. */
    private fun copySound(uri: Uri) {
        thread {
            val target = Store.soundFile(this)
            val part = File(target.path + ".part")
            val error = try {
                contentResolver.openInputStream(uri)!!.use { i -> part.outputStream().use { i.copyTo(it) } }
                check(part.length() > 0 && part.renameTo(target))
                val name = RingtoneManager.getRingtone(this, uri)?.getTitle(this) ?: "своя"
                prefs.edit().putString("sound", uri.toString()).putString("soundName", name).commit()
                null
            } catch (e: Exception) { Log.w("WAAAGH", "cannot copy sound", e); part.delete(); e }
            runOnUiThread {
                val canRead = checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
                if (error != null && !canRead) {
                    pendingSound = uri
                    requestPermissions(arrayOf(Manifest.permission.READ_MEDIA_AUDIO), REQ_AUDIO)
                } else if (error != null) Toast.makeText(this, "Орало сломано! Выбери другое.", Toast.LENGTH_LONG).show()
                else render()
            }
        }
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, results: IntArray) {
        val ok = results.firstOrNull() == PackageManager.PERMISSION_GRANTED
        if (code == REQ_AUDIO) {
            val uri = pendingSound; pendingSound = null
            if (ok && uri != null) copySound(uri)
            else Toast.makeText(this, "Без доступа к музыке это орало не взять.", Toast.LENGTH_LONG).show()
        } else if (code == REQ_POST && !ok)
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }

    private companion object {
        const val REQ_POST = 1
        const val REQ_SOUND = 2
        const val REQ_AUDIO = 3

        fun hm(min: Int) = String.format(Locale.ROOT, "%02d:%02d", min / 60, min % 60)
        fun span(ms: Long): String {
            val m = (ms + 59_999) / 60_000
            return if (m >= 1440) "${m / 1440} Д ${m % 1440 / 60} Ч" else if (m >= 60) "${m / 60} Ч ${m % 60} МИН" else "$m МИН"
        }
    }
}
