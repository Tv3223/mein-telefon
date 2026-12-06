package de.meintelefon.app

import android.os.Bundle
import android.view.Gravity
import android.widget.TextView
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** Rechner in groß: + − × ÷, Komma, Ergebnis riesig. */
class CalcActivity : BaseActivity() {

    private val expr = StringBuilder()
    private lateinit var exprView: TextView
    private lateinit var resultView: TextView
    private var justEvaluated = false

    private val ops = "+−×÷"
    private val fmt = DecimalFormat("#,##0.##########", DecimalFormatSymbols(Locale.GERMANY))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        screen("Rechner", scroll = false)

        exprView = Ui.text(this, "", 32f, C.TEXT).apply {
            gravity = Gravity.END; maxLines = 2
        }
        resultView = Ui.text(this, "0", 60f, bold = true).apply {
            gravity = Gravity.END; maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(24, (60 * Store.textScale(context)).toInt(), 2, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        val display = Ui.col(this).apply {
            background = Ui.shape(C.BG, dp(14).toFloat(), C.TEXT, dp(3))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            addView(exprView, Ui.lp())
            addView(resultView, Ui.lp(MATCH, dp(90)))
        }
        add(display)

        val rows = listOf(
            listOf("C" to 2f, "⌫" to 1f, "÷" to 1f),
            listOf("7" to 1f, "8" to 1f, "9" to 1f, "×" to 1f),
            listOf("4" to 1f, "5" to 1f, "6" to 1f, "−" to 1f),
            listOf("1" to 1f, "2" to 1f, "3" to 1f, "+" to 1f),
            listOf("0" to 2f, "," to 1f, "=" to 1f),
        )
        rows.forEach { keys ->
            val r = Ui.row(this)
            keys.forEach { (k, w) ->
                val color = when {
                    k == "=" -> C.GREEN
                    k == "C" -> C.RED
                    k == "⌫" -> C.ORANGE
                    k in ops -> C.BLUE
                    else -> C.GREY
                }
                val b = Ui.button(this, k, color, if (k == ",") 60f else 44f) {
                    press(k)
                }.apply {
                    minHeight = 0
                    includeFontPadding = false
                    setPadding(0, 0, 0, 0)
                    isHapticFeedbackEnabled = true
                    setOnTouchListener { v, e ->
                        if (e.action == android.view.MotionEvent.ACTION_DOWN) v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                        false
                    }
                }
                if (color != C.GREY) {
                    // Rechenzeichen, C, Löschen und = farbig gefüllt mit schwarzem Zeichen: starker Kontrast
                    b.background = Ui.pressable(this, color, filled = true)
                    b.setTextColor(android.graphics.Color.BLACK)
                } else {
                    // Ziffern: weiße Zahl auf dunklem Grund mit weißem Rand
                    b.background = Ui.pressable(this, C.TEXT)
                }
                r.addView(b, Ui.lp(0, MATCH, w, dp(4)))
            }
            body.addView(r, Ui.lp(MATCH, 0, 1f))
        }
        refresh()
    }

    private fun press(k: String) {
        when (k) {
            "C" -> { expr.clear(); justEvaluated = false }
            "⌫" -> if (expr.isNotEmpty()) expr.deleteCharAt(expr.length - 1)
            "=" -> {
                val r = eval(expr.toString())
                if (r != null) {
                    exprView.text = "$expr ="
                    expr.clear(); expr.append(plain(r))
                    justEvaluated = true
                    resultView.text = fmt.format(r)
                    return
                }
            }
            else -> {
                val isOp = k in ops
                if (justEvaluated && !isOp) expr.clear()
                justEvaluated = false
                if (isOp) {
                    if (expr.isEmpty()) return
                    if (expr.last().toString() in ops) expr.deleteCharAt(expr.length - 1)
                } else if (k == ",") {
                    val lastNum = expr.split(*ops.toCharArray()).last()
                    if ("," in lastNum) return
                    if (lastNum.isEmpty()) expr.append("0")
                }
                expr.append(k)
            }
        }
        refresh()
    }

    private fun refresh() {
        exprView.text = pretty(expr.toString())
        val r = eval(expr.toString())
        resultView.text = when {
            expr.isEmpty() -> "0"
            r != null -> fmt.format(r)
            expr.contains("÷0") && eval(expr.toString()) == null -> "Geht nicht"
            else -> resultView.text
        }
    }

    private fun pretty(s: String) = s.replace("+", " + ").replace("−", " − ").replace("×", " × ").replace("÷", " ÷ ")

    /** Zahl ohne Tausenderpunkte, mit Komma – zum Weiterrechnen. */
    private fun plain(b: BigDecimal) = b.stripTrailingZeros().toPlainString().replace('.', ',')

    /** Rechnet „Punkt vor Strich“. Gibt null zurück, wenn der Ausdruck (noch) unvollständig ist. */
    private fun eval(s: String): BigDecimal? {
        if (s.isEmpty()) return null
        val nums = ArrayList<BigDecimal>()
        val opList = ArrayList<Char>()
        val cur = StringBuilder()
        for (ch in s) {
            if (ch in ops) {
                if (cur.isEmpty()) return null
                nums += cur.toString().replace(',', '.').toBigDecimalOrNull() ?: return null
                cur.clear(); opList += ch
            } else cur.append(ch)
        }
        if (cur.isEmpty()) return null
        nums += cur.toString().replace(',', '.').toBigDecimalOrNull() ?: return null

        // Erst × und ÷
        val n2 = arrayListOf(nums[0])
        val o2 = ArrayList<Char>()
        for (i in opList.indices) {
            val b = nums[i + 1]
            when (opList[i]) {
                '×' -> n2[n2.size - 1] = n2.last().multiply(b, MathContext.DECIMAL64)
                '÷' -> {
                    if (b.signum() == 0) return null
                    n2[n2.size - 1] = n2.last().divide(b, MathContext.DECIMAL64)
                }
                else -> { o2 += opList[i]; n2 += b }
            }
        }
        // Dann + und −
        var r = n2[0]
        for (i in o2.indices) r = if (o2[i] == '+') r.add(n2[i + 1]) else r.subtract(n2[i + 1])
        return r.setScale(10, RoundingMode.HALF_UP).stripTrailingZeros()
    }
}
