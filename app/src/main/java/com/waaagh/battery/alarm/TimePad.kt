package com.waaagh.battery.alarm

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Time as four digits with a cursor. No Android here, so it is unit-tested. */
class TimeDigits(minutes: Int) {
    val d = intArrayOf(minutes / 60 / 10, minutes / 60 % 10, minutes % 60 / 10, minutes % 60 % 10)
    var pos = 0
    val minutes: Int get() = (d[0] * 10 + d[1]) * 60 + d[2] * 10 + d[3]

    fun accepts(n: Int) = when (pos) {
        1 -> d[0] < 2 || n <= 3
        2 -> n <= 5
        else -> true
    }

    fun type(n: Int) {
        if (!accepts(n)) return
        if (pos == 0 && n > 2) {                 // "7" can only mean 07
            d[0] = 0; d[1] = n; pos = 2
            return
        }
        d[pos] = n
        if (pos == 0 && n == 2 && d[1] > 3) d[1] = 0
        pos = (pos + 1) % 4
    }

    fun back() { pos = (pos + 3) % 4 }
}

/** Bottom sheet with a thumb-sized keypad. [extra] goes between the clock and the keys. */
internal fun timeSheet(c: Context, minutes: Int, extra: List<View>, delete: (() -> Unit)?, done: (Int) -> Unit) {
    val t = TimeDigits(minutes)
    val dialog = Dialog(c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
    val col = Ork.column(c)
    val pad = Ork.dp(c, 20)
    col.setPadding(pad, pad, pad, pad)
    col.background = Sheet(c, Look.CARD)

    val digits = ArrayList<TextView>()
    val keys = ArrayList<TextView>()
    fun paint() {
        digits.forEachIndexed { i, v ->
            v.text = t.d[i].toString()
            v.background = Sheet(c, if (i == t.pos) Look.GREEN else Look.IRON)
        }
        keys.forEachIndexed { n, v -> v.isEnabled = t.accepts(n); v.alpha = if (v.isEnabled) 1f else .3f }
    }
    val clock = Ork.row(c).apply { gravity = Gravity.CENTER }
    for (i in 0..3) {
        if (i == 2) clock.addView(Ork.shout(c, ":", 48f), Ork.lp(c, -2).apply { setMargins(Ork.dp(c, 8), 0, Ork.dp(c, 8), 0) })
        val v = Ork.shout(c, "", 52f).apply {
            gravity = Gravity.CENTER
            setOnClickListener { t.pos = i; paint() }
        }
        digits += v
        clock.addView(v, LinearLayout.LayoutParams(0, Ork.dp(c, 80), 1f).apply { if (i % 2 == 1) leftMargin = Ork.dp(c, 8) })
    }
    col.addView(clock)
    extra.forEach { col.addView(it, Ork.lp(c, top = 12)) }

    val byDigit = arrayOfNulls<TextView>(10)
    fun key(n: Int) = Ork.key(c, n.toString(), sp = 26f) { t.type(n); paint() }.also { byDigit[n] = it }
    fun line(vararg v: View) = col.addView(Ork.row(c).apply {
        v.forEachIndexed { i, x -> addView(x, Ork.lp(c, 0, 1f, left = if (i == 0) 0 else 8)) }
    }, Ork.lp(c, top = 8))
    line(key(1), key(2), key(3))
    line(key(4), key(5), key(6))
    line(key(7), key(8), key(9))
    val remove = if (delete != null) Ork.key(c, "СЛОМАТЬ", sp = 16f) { dialog.dismiss(); delete() } else View(c)
    line(remove, key(0), Ork.key(c, "◀", sp = 24f) { t.back(); paint() }.apply { contentDescription = "Назад на цифру" })
    line(Ork.button(c, "НЕ НАДА", Ork.IRON, 20f) { dialog.dismiss() },
        Ork.button(c, "ГАТОВА!", Ork.GREEN, 20f) { dialog.dismiss(); done(t.minutes) })
    byDigit.forEach { keys += it!! }
    paint()

    dialog.setContentView(ScrollView(c).apply { addView(col) })
    dialog.window!!.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setGravity(Gravity.BOTTOM)
        setLayout(-1, -2)
        setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN)
    }
    dialog.show()
}
