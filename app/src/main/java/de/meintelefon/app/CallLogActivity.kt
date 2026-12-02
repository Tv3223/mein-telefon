package de.meintelefon.app

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.CallLog
import android.telecom.TelecomManager
import android.view.View

/** Anrufliste: antippen = zurückrufen, unbekannte Nummern speichern. */
class CallLogActivity : BaseActivity() {

    companion object {
        fun card(a: BaseActivity, e: CallEntry): View {
            val card = Ui.card(a)
            card.addView(Ui.text(a, e.name, 30f, bold = true))
            val color = if (e.type == CallLog.Calls.MISSED_TYPE) 0xFFFF8A80.toInt() else C.MUTED
            card.addView(Ui.text(a, "${CallLogs.label(e.type)} · ${Phone.time(e.date)}", 22f, color))
            card.setOnClickListener { Phone.call(a, e.number) }
            if (!e.known && e.number.isNotBlank()) {
                card.addView(Ui.iconButton(a, R.drawable.ic_contact_add, "Nummer speichern", C.TEAL, 22f) {
                    a.startActivity(Intent(a, ContactEditActivity::class.java).putExtra("number", e.number))
                }.apply { minimumHeight = a.dp(72) }, Ui.lp().apply { topMargin = a.dp(10) })
            }
            return card
        }
    }

    override fun onResume() {
        super.onResume()
        build()
        markSeen(this)
    }

    private fun build() {
        screen("Anrufliste")
        if (!Phone.has(this, Manifest.permission.READ_CALL_LOG)) {
            add(Ui.text(this, "Kein Zugriff auf die Anrufliste.\nBitte in den Einstellungen die Berechtigungen erteilen.", 24f))
            return
        }
        add(Ui.text(this, "Zum Zurückrufen auf einen Eintrag tippen.", 20f, C.MUTED))
        val list = CallLogs.recent(this, 60)
        if (list.isEmpty()) add(Ui.text(this, "Noch keine Anrufe.", 24f))
        list.forEach { add(card(this, it)) }
    }

    private fun markSeen(c: Context) {
        try {
            c.contentResolver.update(
                CallLog.Calls.CONTENT_URI, ContentValues().apply { put(CallLog.Calls.NEW, 0) },
                "${CallLog.Calls.NEW}=1 AND ${CallLog.Calls.TYPE}=${CallLog.Calls.MISSED_TYPE}", null
            )
        } catch (_: Exception) {
        }
        try {
            c.getSystemService(TelecomManager::class.java).cancelMissedCallsNotification()
        } catch (_: Exception) {
        }
        Notifs.cancel(c, Notifs.ID_MISSED)
    }
}
