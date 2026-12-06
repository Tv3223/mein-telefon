package de.meintelefon.app

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Wecker – eine einzige Seite, auf der man ihn direkt stellt (wie ein normaler Wecker):
 * oben, ob er an ist und wann er klingelt; darunter Stunde und Minute mit großen Pfeilen;
 * unten „Jeden Tag / Nur einmal“ und ein großer AN/AUS-Schalter.
 * Jede Änderung gilt sofort – es gibt kein „Speichern“.
 */
class AlarmsActivity : BaseActivity() {
    private lateinit var alarm: Alarm
    private lateinit var hourText: TextView
    private lateinit var minuteText: TextView
    private lateinit var status: TextView
    private lateinit var statusCard: LinearLayout
    private val h = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        alarm = loadSingle()
        build()
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /** Es gibt nur noch einen Wecker. Ältere zusätzliche Wecker werden entfernt. */
    private fun loadSingle(): Alarm {
        val all = Store.alarms(this).sortedByDescending { it.enabled }
        val keep = all.firstOrNull() ?: Alarm(1, 7, 0, false, true)
        all.drop(1).forEach { Alarms.delete(this, it.id) }
        if (all.isEmpty()) Store.saveAlarms(this, listOf(keep))
        return keep
    }

    private fun save(a: Alarm) {
        alarm = a
        Alarms.put(this, a)
    }

    private fun build() {
        screen("Wecker", scroll = false)

        // 1. Zustand: AN (grün) oder AUS (grau)
        statusCard = Ui.card(this, C.CARD)
        status = Ui.text(this, "", 26f, bold = true).apply { gravity = Gravity.CENTER }
        statusCard.addView(status, Ui.lp())
        add(statusCard)

        // 2. Uhrzeit mit Pfeilen – nimmt den meisten Platz ein
        val clock = Ui.row(this)
        hourText = number()
        minuteText = number()
        clock.addView(column(hourText, "Stunde",
            up = { save(alarm.copy(hour = (alarm.hour + 1) % 24, enabled = true)) },
            down = { save(alarm.copy(hour = (alarm.hour + 23) % 24, enabled = true)) }), Ui.lp(0, MATCH, 1f, dp(4)))
        clock.addView(Ui.text(this, ":", 70f, bold = true).apply { gravity = Gravity.CENTER }, Ui.lp(WRAP, MATCH))
        clock.addView(column(minuteText, "Minute",
            up = { save(alarm.copy(minute = (alarm.minute + 1) % 60, enabled = true)) },
            down = { save(alarm.copy(minute = (alarm.minute + 59) % 60, enabled = true)) }), Ui.lp(0, MATCH, 1f, dp(4)))
        body.addView(clock, Ui.lp(MATCH, 0, 1f, dp(6)))
        add(Ui.text(this, "Pfeil gedrückt halten = schneller", 18f, C.MUTED).apply { gravity = Gravity.CENTER })

        // 3. Wiederholen
        val rep = Ui.row(this)
        rep.addView(choice("Jeden Tag", alarm.daily, C.BLUE) { save(alarm.copy(daily = true)) }, Ui.lp(0, MATCH, 1f, dp(4)))
        rep.addView(choice("Nur einmal", !alarm.daily, C.BLUE) { save(alarm.copy(daily = false)) }, Ui.lp(0, MATCH, 1f, dp(4)))
        body.addView(rep, Ui.lp(MATCH, dp(96), 0f, dp(2)))

        // 4. Großer Schalter AN / AUS
        val sw = Ui.row(this)
        sw.addView(choice("🔔 AN", alarm.enabled, C.GREEN) { save(alarm.copy(enabled = true)) }, Ui.lp(0, MATCH, 1f, dp(4)))
        sw.addView(choice("AUS", !alarm.enabled, C.RED) { save(alarm.copy(enabled = false)) }, Ui.lp(0, MATCH, 1f, dp(4)))
        body.addView(sw, Ui.lp(MATCH, dp(120), 0f, dp(2)))

        // 5. Ton (eher für den Helfer)
        add(Ui.button(this, "Ton: ${soundName()}", C.GREY, 20f) { pickSound() }.apply { minHeight = dp(70) })

        refresh()
    }

    /** Anzeige auf den aktuellen Stand bringen, ohne die Seite neu aufzubauen. */
    private fun refresh() {
        hourText.text = String.format("%02d", alarm.hour)
        minuteText.text = String.format("%02d", alarm.minute)
        if (alarm.enabled) {
            status.text = "Wecker ist AN\nklingelt ${Alarms.whenText(alarm)} um ${Alarms.fmt(alarm)} Uhr"
            status.setTextColor(Color.BLACK)
            statusCard.background = Ui.pressable(this, C.GREEN, filled = true)
        } else {
            status.text = "Wecker ist AUS"
            status.setTextColor(C.TEXT)
            statusCard.background = Ui.pressable(this, C.GREY)
        }
        choices.forEach { it() }
    }

    private fun number() = TextView(this).apply {
        setTextColor(C.TEXT)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        maxLines = 1
        includeFontPadding = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 110f)
        setAutoSizeTextTypeUniformWithConfiguration(40, 160, 2, TypedValue.COMPLEX_UNIT_SP)
    }

    private fun column(value: TextView, label: String, up: () -> Unit, down: () -> Unit) = Ui.col(this).apply {
        addView(arrow(R.drawable.ic_arrow_up, up), Ui.lp(MATCH, 0, 1f, dp(3)))
        addView(value, Ui.lp(MATCH, 0, 1.1f))
        addView(arrow(R.drawable.ic_arrow_down, down), Ui.lp(MATCH, 0, 1f, dp(3)))
        addView(Ui.text(this@AlarmsActivity, label, 18f, C.MUTED).apply { gravity = Gravity.CENTER }, Ui.lp())
    }

    /** Pfeil: antippen = 1 Schritt, gedrückt halten = läuft weiter. */
    private fun arrow(icon: Int, step: () -> Unit): View {
        val v = Ui.tile(this, icon, "", C.GREY, showLabel = false) {}.view
        val repeat = object : Runnable {
            override fun run() {
                step(); refresh(); h.postDelayed(this, 110)
            }
        }
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.isPressed = true
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    step(); refresh()
                    h.postDelayed(repeat, 450)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    h.removeCallbacks(repeat)
                }
            }
            true
        }
        return v
    }

    /** Auswahlknopf: ausgewählt = farbig gefüllt mit schwarzer Schrift. */
    private val choices = mutableListOf<() -> Unit>()

    private fun choice(label: String, selectedNow: Boolean, color: Int, onClick: () -> Unit): TextView {
        lateinit var b: TextView
        val isSelected: () -> Boolean = when (label) {
            "Jeden Tag" -> { { alarm.daily } }
            "Nur einmal" -> { { !alarm.daily } }
            "🔔 AN" -> { { alarm.enabled } }
            else -> { { !alarm.enabled } }
        }
        b = Ui.button(this, label, color, 28f) { onClick(); refresh() }.apply { minHeight = 0 }
        val paint = {
            val sel = isSelected()
            b.background = Ui.pressable(this, if (sel) color else C.GREY, filled = sel)
            b.setTextColor(if (sel) Color.BLACK else C.TEXT)
        }
        choices += paint
        paint()
        return b
    }

    // ---------- Ton ----------

    private fun soundUri(): Uri? = Store.alarmSound(this)?.let { Uri.parse(it) }
        ?: RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)

    private fun soundName(): String = try {
        soundUri()?.let { RingtoneManager.getRingtone(this, it)?.getTitle(this) } ?: "Standard"
    } catch (_: Exception) {
        "Standard"
    }

    private fun pickSound() {
        val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Weckton")
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, soundUri())
        try {
            startActivityForResult(i, 7)
        } catch (_: Exception) {
            Phone.toast(this, "Tonauswahl nicht verfügbar")
        }
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 7 || resultCode != RESULT_OK) return
        @Suppress("DEPRECATION")
        val uri = data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        Store.setAlarmSound(this, uri?.toString())
        choices.clear()
        build()
    }
}
