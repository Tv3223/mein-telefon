package de.meintelefon.app

import android.Manifest
import android.content.Intent
import android.provider.Telephony

/** Liste aller SMS-Unterhaltungen. */
class MessagesActivity : BaseActivity() {

    private class Conv(val thread: Long, val address: String, val body: String, val date: Long, var unread: Int)

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun build() {
        screen("Nachrichten")
        add(Ui.button(this, "+ Neue Nachricht schreiben", C.BLUE, 24f) {
            startActivityForResult(Intent(this, ContactsActivity::class.java).putExtra("pick", true), 1)
        })
        if (!Phone.has(this, Manifest.permission.READ_SMS)) {
            add(Ui.text(this, "Kein Zugriff auf die SMS.\nBitte in den Einstellungen die Berechtigungen erteilen.", 24f))
            return
        }
        val map = LinkedHashMap<Long, Conv>()
        try {
            contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE),
                null, null, "${Telephony.Sms.DATE} DESC"
            )?.use {
                var n = 0
                while (it.moveToNext() && n++ < 3000) {
                    val th = it.getLong(0)
                    val conv = map.getOrPut(th) {
                        Conv(th, it.getString(1) ?: "", it.getString(2) ?: "", it.getLong(3), 0)
                    }
                    if (it.getInt(4) == Telephony.Sms.MESSAGE_TYPE_INBOX && it.getLong(3) > Store.seen(this, th)) conv.unread++
                }
            }
        } catch (_: Exception) {
        }
        // Chat-Nachrichten (RCS) stehen nicht im SMS-Speicher – sie werden aus der Benachrichtigung gezeigt
        val recentBodies = map.values.take(50).map { it.body.trim() }.toSet()
        val chats = NotifState.chats.filter { it.text.trim() !in recentBodies }
        if (chats.isNotEmpty()) {
            heading("Neu eingegangen")
            chats.forEach { n ->
                val card = Ui.card(this, C.BLUE)
                card.addView(Ui.text(this, n.title, 26f, bold = true))
                card.addView(Ui.text(this, n.text, 24f, C.TEXT).apply { maxLines = 4 })
                card.addView(Ui.text(this, Phone.time(n.time) + " · Zum Öffnen tippen", 18f, C.MUTED))
                card.setOnClickListener {
                    try {
                        n.open?.send()
                    } catch (_: Exception) {
                        Phone.toast(this, "Nachricht kann nicht geöffnet werden.")
                    }
                }
                add(card)
            }
            heading("Alle SMS")
        }
        if (map.isEmpty()) add(Ui.text(this, "Noch keine Nachrichten.", 22f))
        map.values.take(100).forEach { cv ->
            val card = Ui.card(this, if (cv.unread > 0) C.BLUE else C.CARD)
            val title = Phone.display(this, cv.address) + if (cv.unread > 0) "   • ${cv.unread} neu" else ""
            card.addView(Ui.text(this, title, 26f, bold = true))
            card.addView(Ui.text(this, cv.body, 22f, C.TEXT).apply { maxLines = 2 })
            card.addView(Ui.text(this, Phone.time(cv.date), 18f, C.MUTED))
            card.setOnClickListener {
                startActivity(
                    Intent(this, ThreadActivity::class.java).putExtra("address", cv.address).putExtra("thread", cv.thread)
                )
            }
            add(card)
        }
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val number = data?.getStringExtra("number") ?: return
        if (requestCode == 1 && resultCode == RESULT_OK) {
            startActivity(Intent(this, ThreadActivity::class.java).putExtra("address", number))
        }
    }
}
