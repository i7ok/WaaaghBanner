package com.waaagh.battery.alarm

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.graphics.text.LineBreaker
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import com.waaagh.battery.R

/**
 * The banner's look for the rest of the app: straight steel sheets for everything,
 * jagged painted plates (source/ui, tools/make_ui_assets.py) only for the big buttons. */
internal object Ork {
    val GREEN = R.drawable.ui_button_green
    val RED = R.drawable.ui_button_red
    val IRON = R.drawable.ui_button_iron
    val YELLOW = 0xFFE8A800.toInt()
    val LIME = 0xFF7FC21B.toInt()
    val BONE = 0xFFF0E3C2.toInt()
    val DIM = 0xFFB9A98A.toInt()

    val FONT: Typeface = Typeface.create(Typeface.create("sans-serif-condensed", Typeface.NORMAL), 900, false)

    fun dp(c: Context, v: Number) = Math.round(v.toFloat() * c.resources.displayMetrics.density)

    /** Loud text; two lines are split evenly. */
    fun shout(c: Context, s: String, sp: Float, color: Int = BONE): TextView = TextView(c).apply {
        text = s; textSize = sp; setTextColor(color); typeface = FONT; includeFontPadding = false
        breakStrategy = LineBreaker.BREAK_STRATEGY_BALANCED
    }

    fun note(c: Context, s: String): TextView = TextView(c).apply { text = s; textSize = 15f; setTextColor(DIM) }

    /** The main button of a screen: a jagged painted plate. */
    fun button(c: Context, s: String, paint: Int, sp: Float = 22f, run: () -> Unit): TextView =
        press(c, s, sp, Plate(c, paint), Plate(c, paint), run).apply { minHeight = dp(c, 72) }

    /** Any other button: a straight sheet. */
    fun key(c: Context, s: String, look: Look = Look.IRON, sp: Float = 18f, run: () -> Unit): TextView =
        press(c, s, sp, Sheet(c, look), Sheet(c, look), run).apply { minHeight = dp(c, 52) }

    private fun press(c: Context, s: String, sp: Float, back: Drawable, mask: Drawable, run: () -> Unit) = shout(c, s, sp).apply {
        gravity = Gravity.CENTER
        setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8))
        background = back
        foreground = RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), null, mask)      // the flash keeps the shape
        setOnClickListener { run() }
    }

    fun column(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    fun row(c: Context) = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL }

    fun card(c: Context) = column(c).apply {
        background = Sheet(c, Look.CARD)
        val p = dp(c, 20)
        setPadding(p, p, p, p)
    }

    fun lp(c: Context, w: Int = -1, weight: Float = 0f, top: Int = 0, left: Int = 0) =
        LinearLayout.LayoutParams(w, -2, weight).apply { topMargin = dp(c, top); leftMargin = dp(c, left) }

    fun toggle(c: Context, name: String, on: Boolean, changed: (Boolean) -> Unit) = Switch(c).apply {
        contentDescription = name
        val checked = intArrayOf(android.R.attr.state_checked)
        trackDrawable = StateListDrawable().apply {
            addState(checked, Sprite(c, R.drawable.ui_switch_on, 80, 33))
            addState(intArrayOf(), Sprite(c, R.drawable.ui_switch_off, 80, 33))
        }
        thumbDrawable = Sprite(c, R.drawable.ui_switch_bolt, 34, 35)
        trackTintList = null
        thumbTintList = null
        switchMinWidth = dp(c, 80)
        minHeight = dp(c, 48)
        isChecked = on
        setOnCheckedChangeListener { _, x -> changed(x) }
    }

    /** Seven day plates; reports the new mask. */
    fun days(c: Context, mask: Int, changed: (Int) -> Unit) = row(c).apply {
        var m = mask
        for (i in 0..6) {
            val bit = 1 shl i
            val t = shout(c, Alarm.DAYS[i], 16f).apply { gravity = Gravity.CENTER }
            fun paint() {
                val on = m and bit != 0
                t.background = Sheet(c, if (on) Look.GREEN else Look.IRON)
                t.setTextColor(if (on) BONE else DIM)
                t.isSelected = on
            }
            paint()
            t.setOnClickListener { m = m xor bit; paint(); changed(m) }
            addView(t, LinearLayout.LayoutParams(0, dp(c, 46), 1f).apply { if (i > 0) leftMargin = dp(c, 5) })
        }
    }
}

internal enum class Look(val fill: Int, val edge: Int) {
    CARD(0xFF1B1815.toInt(), 0xFF5A4C40.toInt()),
    IRON(0xFF322C27.toInt(), 0xFF6A5B4E.toInt()),
    GREEN(0xFF2C5A10.toInt(), 0xFF7FC21B.toInt()),
}

/** A straight sheet with cut corners. Cards also get the metal texture and a small rivet in every corner. */
internal class Sheet(c: Context, private val look: Look) : Drawable() {
    private val d = c.resources.displayMetrics.density
    private val metal = if (look == Look.CARD) Pictures.get(c, R.drawable.ui_card) else null
    private val corner = (if (look == Look.CARD) 12 else 7) * d
    private val shape = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = look.fill }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = look.edge; style = Paint.Style.STROKE; strokeWidth = 1.5f * d }
    private val picture = Paint(Paint.FILTER_BITMAP_FLAG)
    private val rivet = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onBoundsChange(b: Rect) {
        val i = edge.strokeWidth / 2
        val l = b.left + i; val t = b.top + i; val r = b.right - i; val m = b.bottom - i
        shape.rewind()
        shape.moveTo(l + corner, t); shape.lineTo(r - corner, t); shape.lineTo(r, t + corner); shape.lineTo(r, m - corner)
        shape.lineTo(r - corner, m); shape.lineTo(l + corner, m); shape.lineTo(l, m - corner); shape.lineTo(l, t + corner)
        shape.close()
    }

    override fun draw(c: Canvas) {
        c.drawPath(shape, fill)
        if (metal != null) {
            c.save()
            c.clipPath(shape)
            c.drawBitmap(metal, CALM, bounds, picture)
            c.restore()
        }
        c.drawPath(shape, edge)
        if (metal != null) for (x in floatArrayOf(bounds.left + 12 * d, bounds.right - 12 * d))
            for (y in floatArrayOf(bounds.top + 12 * d, bounds.bottom - 12 * d)) {
                rivet.color = 0xFF0E0C0A.toInt(); c.drawCircle(x, y + .7f * d, 3.4f * d, rivet)
                rivet.color = 0xFF8A7460.toInt(); c.drawCircle(x, y, 2.8f * d, rivet)
                rivet.color = 0xFFCDB79B.toInt(); c.drawCircle(x - .8f * d, y - .8f * d, 1f * d, rivet)
            }
    }

    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object { val CALM = Rect(280, 170, 850, 550) }   // the part of ui_card without rust
}

private object Pictures {
    private val cache = HashMap<Int, Bitmap>()
    fun get(c: Context, res: Int): Bitmap = cache.getOrPut(res) { BitmapFactory.decodeResource(c.resources, res) }
}

/** A picture of a fixed size. */
private class Sprite(c: Context, res: Int, w: Int, h: Int) : Drawable() {
    private val bmp = Pictures.get(c, res)
    private val w = Ork.dp(c, w)
    private val h = Ork.dp(c, h)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    override fun draw(c: Canvas) = c.drawBitmap(bmp, null, bounds, paint)
    override fun getIntrinsicWidth() = w
    override fun getIntrinsicHeight() = h
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A painted plate of any size: corners with rivets keep their proportions, only the edges and the middle stretch. */
internal class Plate(c: Context, res: Int) : Drawable() {
    private val bmp = Pictures.get(c, res)
    private val cx = 150
    private val cy = 120
    private val maxCorner = 40 * c.resources.displayMetrics.density
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val src = Rect()
    private val dst = RectF()

    override fun draw(c: Canvas) {
        val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
        if (w <= 0 || h <= 0) return
        val k = minOf(h / bmp.height, w / (2 * cx), maxCorner / cx)
        val sx = intArrayOf(0, cx, bmp.width - cx, bmp.width)
        val sy = intArrayOf(0, cy, bmp.height - cy, bmp.height)
        val dx = floatArrayOf(0f, cx * k, w - cx * k, w)
        val dy = floatArrayOf(0f, cy * k, h - cy * k, h)
        for (i in 0..2) for (j in 0..2) {
            src.set(sx[i], sy[j], sx[i + 1], sy[j + 1])
            dst.set(bounds.left + dx[i], bounds.top + dy[j], bounds.left + dx[i + 1], bounds.top + dy[j + 1])
            if (dst.width() > 0 && dst.height() > 0) c.drawBitmap(bmp, src, dst, paint)
        }
    }

    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Ork checks. */
internal class Checks(c: Context) : Drawable() {
    private val cell = 7 * c.resources.displayMetrics.density
    private val p = Paint()
    override fun draw(c: Canvas) {
        var i = 0
        while (i * cell < bounds.width()) {
            for (j in 0..1) {
                p.color = if ((i + j) % 2 == 0) 0xFFD8C9A3.toInt() else 0xFF15110E.toInt()
                c.drawRect(bounds.left + i * cell, bounds.top + j * cell, bounds.left + (i + 1) * cell, bounds.top + (j + 1) * cell, p)
            }
            i++
        }
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
