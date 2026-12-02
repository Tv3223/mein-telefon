package de.meintelefon.app

import android.os.Bundle
import android.view.Gravity
import android.widget.TextView

/** Große Wähltastatur. */
class DialerActivity : BaseActivity() {

    private val number = StringBuilder()
    private lateinit var display: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent?.data?.schemeSpecificPart?.let { number.append(it) }

        screen("Nummer wählen", scroll = false)
        display = Ui.text(this, "", 40f, bold = true).apply {
            gravity = Gravity.CENTER
            background = Ui.shape(C.BG, dp(14).toFloat(), C.TEXT, dp(3))
            setPadding(dp(8), dp(16), dp(8), dp(16))
            maxLines = 1
        }
        add(display)
        refresh()

        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("*", "0", "#")).forEach { keys ->
            val r = Ui.row(this)
            keys.forEach { k ->
                val b = Ui.button(this, k, C.GREY, 36f) { number.append(k); refresh() }
                if (k == "0") b.setOnLongClickListener { number.append("+"); refresh(); true }
                r.addView(b, Ui.lp(0, MATCH, 1f, dp(5)))
            }
            body.addView(r, Ui.lp(MATCH, 0, 1f))
        }

        // Löschen (Bild) und Anrufen (grüne Fläche mit Hörer)
        val r = Ui.row(this)
        r.addView(Ui.tile(this, R.drawable.ic_backspace, "", C.ORANGE, showLabel = false) {
            if (number.isNotEmpty()) number.deleteCharAt(number.length - 1); refresh()
        }.view.apply {
            contentDescription = "Löschen"
            setOnLongClickListener { number.clear(); refresh(); true }
        }, Ui.lp(0, MATCH, 1f, dp(5)))
        r.addView(Ui.tile(this, R.drawable.ic_phone, "", C.GREEN, showLabel = false, filled = true) {
            if (number.isEmpty()) Phone.toast(this, "Bitte zuerst eine Nummer eintippen.")
            else Phone.call(this, number.toString())
        }.view.apply { contentDescription = "Anrufen" }, Ui.lp(0, MATCH, 2f, dp(5)))
        body.addView(r, Ui.lp(MATCH, 0, 1.3f))
    }

    private fun refresh() {
        display.text = if (number.isEmpty()) " " else number.toString()
    }
}
