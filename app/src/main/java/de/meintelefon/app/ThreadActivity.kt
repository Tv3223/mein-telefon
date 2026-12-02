package de.meintelefon.app

import android.Manifest
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import java.util.Locale

/** Eine Unterhaltung: Nachrichten lesen, vorlesen lassen, antworten. */
class ThreadActivity : BaseActivity(), TextToSpeech.OnInitListener {

    private var address = ""
    private var thread = -1L
    private lateinit var list: LinearLayout
    private lateinit var scroll: ScrollView
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val h = Handler(Looper.getMainLooper())
    private val observer = object : ContentObserver(h) {
        override fun onChange(selfChange: Boolean) = load()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        address = intent.getStringExtra("address")
            ?: intent.data?.schemeSpecificPart?.substringBefore('?')?.trim() ?: ""
        thread = intent.getLongExtra("thread", -1)
        if (thread < 0 && address.isNotBlank()) {
            thread = try {
                Telephony.Threads.getOrCreateThreadId(this, address)
            } catch (_: Exception) {
                -1
            }
        }

        screen(Phone.display(this, address), scroll = false, action = "Anrufen" to { Phone.call(this, address) })

        scroll = ScrollView(this)
        list = Ui.col(this)
        scroll.addView(list)
        body.addView(scroll, Ui.lp(MATCH, 0, 1f))

        val input = Ui.input(this, "Nachricht schreiben …").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 4
        }
        val r = Ui.row(this).apply { gravity = Gravity.BOTTOM }
        r.addView(input, Ui.lp(0, WRAP, 1f, dp(4)))
        r.addView(Ui.button(this, "Senden", C.BLUE, 24f) { send(input) }, Ui.lp(WRAP, WRAP, 0f, dp(4)))
        body.addView(r, Ui.lp())

        tts = TextToSpeech(this, this)
        load()
    }

    override fun onStart() {
        super.onStart()
        if (Phone.has(this, Manifest.permission.READ_SMS)) {
            contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
        }
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(observer)
        super.onStop()
    }

    override fun onDestroy() {
        tts?.shutdown()
        h.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.GERMAN
            ttsReady = true
        }
    }

    private fun load() {
        list.removeAllViews()
        if (!Phone.has(this, Manifest.permission.READ_SMS)) {
            list.addView(Ui.text(this, "Kein Zugriff auf die SMS.\nBitte in den Einstellungen die Berechtigungen erteilen.", 24f))
            return
        }
        list.addView(Ui.text(this, "Auf eine Nachricht tippen, um sie vorlesen zu lassen.", 18f, C.MUTED), Ui.lp(MATCH, WRAP, 0f, dp(6)))

        data class Msg(val body: String, val date: Long, val incoming: Boolean)
        val msgs = ArrayList<Msg>()
        val (sel, args) = if (thread >= 0) "${Telephony.Sms.THREAD_ID}=?" to arrayOf(thread.toString())
        else "${Telephony.Sms.ADDRESS}=?" to arrayOf(address)
        try {
            contentResolver.query(
                Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE),
                sel, args, "${Telephony.Sms.DATE} DESC"
            )?.use {
                while (it.moveToNext() && msgs.size < 200) {
                    msgs.add(Msg(it.getString(0) ?: "", it.getLong(1), it.getInt(2) == Telephony.Sms.MESSAGE_TYPE_INBOX))
                }
            }
        } catch (_: Exception) {
        }
        msgs.reverse()
        if (msgs.isEmpty()) list.addView(Ui.text(this, "Noch keine Nachrichten.", 22f), Ui.lp(MATCH, WRAP, 0f, dp(6)))

        val maxW = (resources.displayMetrics.widthPixels * 0.85).toInt()
        msgs.forEach { m ->
            val wrap = Ui.col(this).apply { gravity = if (m.incoming) Gravity.START else Gravity.END }
            val bubble = Ui.text(this, m.body, 26f).apply {
                background = Ui.pressable(this@ThreadActivity, if (m.incoming) C.CARD else C.BLUE)
                val p = dp(14); setPadding(p, p, p, p)
                maxWidth = maxW
                setOnClickListener { speak(m.body) }
            }
            wrap.addView(bubble, Ui.lp(WRAP, WRAP))
            wrap.addView(Ui.text(this, (if (m.incoming) "" else "Gesendet · ") + Phone.time(m.date), 16f, C.MUTED), Ui.lp(WRAP, WRAP))
            list.addView(wrap, Ui.lp(MATCH, WRAP, 0f, dp(6)))
        }
        if (thread >= 0) Store.setSeen(this, thread, System.currentTimeMillis())
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun send(input: android.widget.EditText) {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        if (address.isBlank()) {
            Phone.toast(this, "Keine Nummer vorhanden."); return
        }
        if (!Phone.has(this, Manifest.permission.SEND_SMS)) {
            Phone.toast(this, "SMS senden ist noch nicht erlaubt. Bitte in den Einstellungen die Berechtigungen erteilen.")
            return
        }
        if (Phone.sendSms(this, address, text)) {
            input.setText("")
            Phone.toast(this, "Nachricht gesendet.")
            h.postDelayed({ load() }, 1500)
        } else {
            Phone.toast(this, "Senden hat nicht geklappt.")
        }
    }

    private fun speak(s: String) {
        if (ttsReady) tts?.speak(s, TextToSpeech.QUEUE_FLUSH, null, "nachricht")
        else Phone.toast(this, "Vorlesen ist gerade nicht verfügbar.")
    }
}
