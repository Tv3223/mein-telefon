package de.meintelefon.app

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.BatteryManager
import android.widget.ImageView
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Farben: schwarzer Hintergrund, weiße Schrift.
 * Knöpfe sind fast schwarz mit einem hellen farbigen Rand; Bilder in der hellen Farbe.
 */
object C {
    val BG = Color.BLACK
    val TILE = 0xFF141414.toInt()
    val CARD = 0xFF9E9E9E.toInt()      // Randfarbe für neutrale Karten
    val TEXT = Color.WHITE
    val MUTED = 0xFFE6E6E6.toInt()
    val GREEN = 0xFF5CE68A.toInt()
    val BLUE = 0xFF6CB4FF.toInt()
    val ORANGE = 0xFFFFA64D.toInt()
    val PURPLE = 0xFFD39BFF.toInt()
    val RED = 0xFFFF5C5C.toInt()
    val GREY = 0xFFBDBDBD.toInt()
    val TEAL = 0xFF4DE3D6.toInt()
    val WARN = 0xFFFFD54F.toInt()
    val YELLOW = 0xFFFFE066.toInt()
    val ALERT = 0xFFD50000.toInt()
}

/** Große, eindeutige Akku-Anzeige: Balken in Ampelfarbe und Prozentzahl. */
class BatteryView(c: Context) : View(c) {
    private var level = -1
    private var charging = false
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = C.TEXT; strokeWidth = c.dp(3).toFloat()
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = C.TEXT; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER
    }
    private val txtStroke = Paint(txt).apply {
        color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = c.dp(4).toFloat()
    }

    fun update(i: Intent?) {
        i ?: return
        val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        level = if (l >= 0 && s > 0) l * 100 / s else -1
        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
        charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        contentDescription = "Akku $level Prozent"
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val tip = h * 0.18f
        val sw = outline.strokeWidth
        val body = RectF(sw, sw, w - tip - sw, h - sw)
        val r = h * 0.18f
        if (level >= 0) {
            fill.color = when {
                level <= 20 -> 0xFFE53935.toInt()
                level <= 50 -> 0xFFF9A825.toInt()
                else -> 0xFF2E9E44.toInt()
            }
            val inner = RectF(body.left + sw, body.top + sw, body.left + sw + (body.width() - 2 * sw) * level / 100f, body.bottom - sw)
            canvas.drawRoundRect(inner, r * 0.6f, r * 0.6f, fill)
        }
        canvas.drawRoundRect(body, r, r, outline)
        fill.color = C.TEXT
        canvas.drawRect(w - tip - sw, h * 0.3f, w - sw, h * 0.7f, fill)
        val label = if (level < 0) "?" else (if (charging) "⚡$level %" else "$level %")
        txt.textSize = h * 0.55f
        txtStroke.textSize = txt.textSize
        val y = body.centerY() - (txt.descent() + txt.ascent()) / 2
        canvas.drawText(label, body.centerX(), y, txtStroke)
        canvas.drawText(label, body.centerX(), y, txt)
    }
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

/** Schriftgröße in sp, multipliziert mit der eingestellten Vergrößerung. */
fun TextView.size(sp: Float) = setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * Store.textScale(context))

object Ui {
    fun shape(color: Int, radius: Float, stroke: Int? = null, strokeWidth: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius
        if (stroke != null) setStroke(strokeWidth, stroke)
    }

    /** Fast schwarze Fläche mit hellem Farbrand – oder (filled) ganz in der Farbe. */
    fun pressable(c: Context, color: Int, filled: Boolean = false) = RippleDrawable(
        ColorStateList.valueOf(0x55FFFFFF),
        if (filled) shape(color, c.dp(18).toFloat()) else shape(C.TILE, c.dp(18).toFloat(), color, c.dp(3)),
        null
    )

    fun text(c: Context, s: CharSequence, sp: Float = 24f, color: Int = C.TEXT, bold: Boolean = false) =
        TextView(c).apply {
            text = s
            setTextColor(color)
            size(sp)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    fun button(c: Context, s: CharSequence, color: Int, sp: Float = 26f, onClick: () -> Unit) =
        TextView(c).apply {
            text = s
            setTextColor(C.TEXT)
            size(sp)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = pressable(c, color)
            val p = c.dp(14)
            setPadding(p, p, p, p)
            minHeight = c.dp(84)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    fun card(c: Context, color: Int = C.CARD) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = pressable(c, color)
        val p = c.dp(16)
        setPadding(p, p, p, p)
    }

    fun input(c: Context, hint: String, phone: Boolean = false) = EditText(c).apply {
        this.hint = hint
        setTextColor(Color.WHITE)
        setHintTextColor(0xFF9E9E9E.toInt())
        size(26f)
        background = shape(Color.BLACK, c.dp(14).toFloat(), Color.WHITE, c.dp(3))
        val p = c.dp(14)
        setPadding(p, p, p, p)
        inputType = if (phone) InputType.TYPE_CLASS_PHONE
        else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    }

    fun col(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    fun row(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }

    /** Kachel: großes Bild, darunter (optional) ein kurzes Wort. */
    class Tile(val view: LinearLayout, val shape: GradientDrawable, val color: Int)

    fun tile(
        c: Context, icon: Int, label: String, color: Int,
        drawable: Drawable? = null, showLabel: Boolean = true, labelSp: Float = 24f,
        filled: Boolean = false, onClick: () -> Unit,
    ): Tile {
        val fg = if (filled) Color.BLACK else color
        val shape = if (filled) shape(color, c.dp(20).toFloat())
        else shape(C.TILE, c.dp(20).toFloat(), color, c.dp(3))
        val v = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = RippleDrawable(ColorStateList.valueOf(0x66FFFFFF), shape, null)
            val p = c.dp(10)
            setPadding(p, p, p, p)
            isClickable = true
            isFocusable = true
            contentDescription = label
            setOnClickListener { onClick() }
        }
        val img = ImageView(c).apply {
            if (drawable != null) setImageDrawable(drawable)
            else {
                setImageResource(icon)
                imageTintList = ColorStateList.valueOf(fg)
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        v.addView(img, LinearLayout.LayoutParams(MATCH, 0, 1f))
        if (showLabel && label.isNotEmpty()) {
            v.addView(TextView(c).apply {
                text = label
                setTextColor(if (filled) Color.BLACK else C.TEXT)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                maxLines = 1
                size(labelSp)
                setAutoSizeTextTypeUniformWithConfiguration(
                    12, (labelSp * Store.textScale(c)).toInt().coerceAtLeast(13), 1, TypedValue.COMPLEX_UNIT_SP
                )
            }, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        return Tile(v, shape, if (filled) color else C.TILE)
    }

    /** Kachel blinkt rot (z. B. bei neuer Nachricht oder verpasstem Anruf). */
    fun blink(t: Tile): ValueAnimator = ValueAnimator.ofArgb(t.color, C.ALERT).apply {
        duration = 700
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { t.shape.setColor(it.animatedValue as Int) }
        start()
    }

    /** Breiter Knopf mit Bild links und Text rechts. */
    fun iconButton(c: Context, icon: Int, label: String, color: Int, sp: Float = 28f, onClick: () -> Unit) =
        LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pressable(c, color)
            val p = c.dp(14)
            setPadding(p, p, p, p)
            minimumHeight = c.dp(96)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            addView(ImageView(c).apply {
                setImageResource(icon)
                imageTintList = ColorStateList.valueOf(color)
            }, LinearLayout.LayoutParams(c.dp(56), c.dp(56)))
            addView(text(c, label, sp, bold = true).apply { setPadding(c.dp(16), 0, 0, 0) }, LinearLayout.LayoutParams(0, WRAP, 1f))
        }

    fun lp(w: Int = MATCH, h: Int = WRAP, weight: Float = 0f, m: Int = 0) =
        LinearLayout.LayoutParams(w, h, weight).apply { setMargins(m, m, m, m) }

    /** Abstand zu Statusleiste, Navigationsleiste und Tastatur. */
    fun applyInsets(v: View) {
        v.setOnApplyWindowInsetsListener { view, ins ->
            val b = ins.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout()
            )
            view.setPadding(b.left, b.top, b.right, b.bottom)
            ins
        }
    }
}

/** Grundgerüst jeder Seite: großer Zurück-Knopf, Titel, Inhalt. */
abstract class BaseActivity : Activity() {
    lateinit var body: LinearLayout

    fun screen(
        title: String?,
        scroll: Boolean = true,
        action: Pair<String, () -> Unit>? = null,
        actionColor: Int = C.GREEN,
    ): LinearLayout {
        val root = Ui.col(this).apply { setBackgroundColor(C.BG) }
        Ui.applyInsets(root)
        val m = dp(6)
        if (title != null) {
            val head = Ui.row(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(m, m, m, m)
            }
            head.addView(Ui.button(this, "‹ Zurück", C.GREY, 22f) { finish() }, Ui.lp(WRAP, WRAP, 0f, m))
            // Lange Wörter (z. B. „Nachrichten“) nie mitten im Wort umbrechen: Schrift wird stattdessen kleiner
            val words = title.split(" ").size
            head.addView(Ui.text(this, title, 26f, bold = true).apply {
                maxLines = words.coerceAtMost(2)
                setAutoSizeTextTypeUniformWithConfiguration(14, (26 * Store.textScale(context)).toInt(), 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            }, Ui.lp(0, dp(if (words > 1) 96 else 60), 1f, m))
            if (action != null) {
                head.addView(Ui.button(this, action.first, actionColor, 22f, action.second), Ui.lp(WRAP, WRAP, 0f, m))
            }
            root.addView(head, Ui.lp())
        }
        body = Ui.col(this).apply {
            val p = dp(10)
            setPadding(p, p, p, p)
        }
        if (scroll) {
            val sv = ScrollView(this).apply {
                isFillViewport = true
                addView(body, ViewGroup.LayoutParams(MATCH, WRAP))
            }
            root.addView(sv, Ui.lp(MATCH, 0, 1f))
        } else {
            root.addView(body, Ui.lp(MATCH, 0, 1f))
        }
        setContentView(root)
        return body
    }

    fun add(v: View, h: Int = WRAP) {
        body.addView(v, Ui.lp(MATCH, h, 0f, dp(6)))
    }

    fun heading(s: String) {
        add(Ui.text(this, s, 22f, C.YELLOW, bold = true).apply { setPadding(0, dp(14), 0, 0) })
    }

    fun open(cls: Class<*>) = startActivity(android.content.Intent(this, cls))
}
