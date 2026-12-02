package de.meintelefon.app

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity

/**
 * Wecker-Übersicht: jeder Wecker als große Karte mit riesiger Uhrzeit
 * und einem eindeutigen AN/AUS-Schalter.
 */
class AlarmsActivity : BaseActivity() {
    override fun onResume() {
        super.onResume()
        build()
    }

    private fun build() {
        screen("Wecker")
        val alarms = Store.alarms(this).sortedBy { it.hour * 60 + it.minute }

        if (alarms.isEmpty()) {
            add(Ui.text(this, "Es ist noch kein Wecker gestellt.", 26f).apply { gravity = Gravity.CENTER })
        }

        alarms.forEach { a ->
            val card = Ui.card(this, if (a.enabled) C.PURPLE else C.CARD)
            val r = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
            r.addView(Ui.text(this, Alarms.fmt(a), 60f, if (a.enabled) C.TEXT else 0xFF8A8A8A.toInt(), bold = true).apply {
                includeFontPadding = false
            }, Ui.lp(0, WRAP, 1f))
            // AN = grüne Fläche, AUS = grauer Rand – auf einen Blick erkennbar
            r.addView(
                Ui.tile(this, R.drawable.ic_alarm, if (a.enabled) "AN" else "AUS", if (a.enabled) C.GREEN else C.GREY,
                    labelSp = 26f, filled = a.enabled) {
                    val now = a.copy(enabled = !a.enabled)
                    Alarms.put(this, now)
                    if (now.enabled) Phone.toast(this, "Wecker klingelt ${Alarms.whenText(now)} um ${Alarms.fmt(now)} Uhr.")
                    build()
                }.view, Ui.lp(dp(130), dp(120))
            )
            card.addView(r, Ui.lp())
            val info = if (!a.enabled) "Ausgeschaltet"
            else (if (a.daily) "Jeden Tag" else "Nur einmal") + " · klingelt " + Alarms.whenText(a)
            card.addView(Ui.text(this, info, 22f, C.MUTED))
            card.setOnClickListener { startActivity(Intent(this, AlarmEditActivity::class.java).putExtra("id", a.id)) }
            add(card)
        }

        add(Ui.iconButton(this, R.drawable.ic_alarm, "Neuen Wecker stellen", C.PURPLE, 26f) {
            open(AlarmEditActivity::class.java)
        }.apply { minimumHeight = dp(110) })
        if (alarms.isNotEmpty()) add(Ui.text(this, "Zum Ändern auf einen Wecker tippen.", 18f, C.MUTED))
    }
}

/**
 * Wecker stellen: Stunde und Minute mit großen Pfeilen hoch/runter,
 * darunter „Jeden Tag“ oder „Nur einmal“.
 */
class AlarmEditActivity : BaseActivity() {
    private var hour = 7
    private var minute = 0
    private var daily = true
    private var existing: Alarm? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        existing = Store.alarms(this).firstOrNull { it.id == intent.getIntExtra("id", -1) }
        existing?.let { hour = it.hour; minute = it.minute; daily = it.daily }
        build()
    }

    private fun build() {
        val ex = existing
        screen(if (ex == null) "Neuer Wecker" else "Wecker ändern")

        // Uhr: zwei Spalten mit ▲ Zahl ▼
        val clock = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        clock.addView(column(String.format("%02d", hour), "Stunde",
            up = { hour = (hour + 1) % 24 }, down = { hour = (hour + 23) % 24 }), Ui.lp(0, WRAP, 1f))
        clock.addView(Ui.text(this, ":", 70f, bold = true).apply { gravity = Gravity.CENTER }, Ui.lp(WRAP, WRAP))
        clock.addView(column(String.format("%02d", minute), "Minute",
            up = { minute = (minute + 5) % 60 }, down = { minute = (minute + 55) % 60 }), Ui.lp(0, WRAP, 1f))
        add(clock)
        add(Ui.text(this, "Minuten springen in 5er-Schritten.", 18f, C.MUTED).apply { gravity = Gravity.CENTER })

        // Wiederholen: zwei große Auswahlknöpfe
        val rep = Ui.row(this)
        rep.addView(Ui.button(this, "Jeden Tag", if (daily) C.BLUE else C.GREY, 24f) { daily = true; build() }.apply {
            if (daily) background = Ui.pressable(this@AlarmEditActivity, C.BLUE, filled = true)
            if (daily) setTextColor(android.graphics.Color.BLACK)
        }, Ui.lp(0, WRAP, 1f, dp(4)))
        rep.addView(Ui.button(this, "Nur einmal", if (!daily) C.BLUE else C.GREY, 24f) { daily = false; build() }.apply {
            if (!daily) background = Ui.pressable(this@AlarmEditActivity, C.BLUE, filled = true)
            if (!daily) setTextColor(android.graphics.Color.BLACK)
        }, Ui.lp(0, WRAP, 1f, dp(4)))
        body.addView(rep, Ui.lp().apply { topMargin = dp(12) })

        add(Ui.tile(this, R.drawable.ic_check, "Speichern", C.GREEN, labelSp = 30f, filled = true) {
            val a = Alarm(ex?.id ?: Store.newAlarmId(this), hour, minute, true, daily)
            Alarms.put(this, a)
            Phone.toast(this, "Wecker klingelt ${Alarms.whenText(a)} um ${Alarms.fmt(a)} Uhr.")
            finish()
        }.view, dp(150))

        if (ex != null) {
            add(Ui.button(this, "Wecker löschen", C.RED, 24f) {
                Alarms.delete(this, ex.id); finish()
            })
        }
    }

    private fun column(value: String, label: String, up: () -> Unit, down: () -> Unit) = Ui.col(this).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        addView(Ui.tile(this@AlarmEditActivity, R.drawable.ic_arrow_up, "", C.GREY, showLabel = false) { up(); build() }.view,
            Ui.lp(MATCH, dp(96), 0f, dp(4)))
        addView(Ui.text(this@AlarmEditActivity, value, 84f, bold = true).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
        }, Ui.lp())
        addView(Ui.tile(this@AlarmEditActivity, R.drawable.ic_arrow_down, "", C.GREY, showLabel = false) { down(); build() }.view,
            Ui.lp(MATCH, dp(96), 0f, dp(4)))
        addView(Ui.text(this@AlarmEditActivity, label, 20f, C.MUTED).apply { gravity = Gravity.CENTER }, Ui.lp())
    }
}
