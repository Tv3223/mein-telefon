package de.meintelefon.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class Note(val id: Long, val text: String, val time: Long)

/** Notizen, gespeichert auf dem Handy (neueste zuerst). */
object Notes {
    private fun p(c: Context) = c.getSharedPreferences("notizen", Context.MODE_PRIVATE)

    fun all(c: Context): List<Note> {
        val arr = JSONArray(p(c).getString("list", "[]"))
        return List(arr.length()) {
            val o = arr.getJSONObject(it)
            Note(o.getLong("id"), o.getString("t"), o.getLong("time"))
        }.sortedByDescending { it.time }
    }

    private fun save(c: Context, l: List<Note>) {
        val arr = JSONArray()
        l.forEach { arr.put(JSONObject().put("id", it.id).put("t", it.text).put("time", it.time)) }
        p(c).edit().putString("list", arr.toString()).apply()
    }

    fun get(c: Context, id: Long) = all(c).firstOrNull { it.id == id }

    fun put(c: Context, n: Note) = save(c, all(c).filter { it.id != n.id } + n)

    fun delete(c: Context, id: Long) = save(c, all(c).filter { it.id != id })
}

/** Übersicht: großer Knopf „Neue Notiz“, darunter alle Notizen als Karten. */
class NotesActivity : BaseActivity() {
    override fun onResume() {
        super.onResume()
        build()
    }

    private fun build() {
        screen("Notizen")
        add(Ui.iconButton(this, R.drawable.ic_note, "Neue Notiz schreiben", C.YELLOW, 26f) {
            open(NoteEditActivity::class.java)
        }.apply { minimumHeight = dp(110) })
        val notes = Notes.all(this)
        if (notes.isEmpty()) add(Ui.text(this, "Noch keine Notizen.", 24f).apply { gravity = Gravity.CENTER })
        notes.forEach { n ->
            val card = Ui.card(this, C.YELLOW)
            card.addView(Ui.text(this, n.text.ifBlank { "(leer)" }, 26f, bold = true).apply { maxLines = 3 })
            card.addView(Ui.text(this, Phone.time(n.time), 18f, C.MUTED))
            card.setOnClickListener { startActivity(Intent(this, NoteEditActivity::class.java).putExtra("id", n.id)) }
            add(card)
        }
    }
}

/**
 * Eine Notiz schreiben oder lesen: großes Textfeld (Diktat über die große Tastatur),
 * „Vorlesen“ und „Löschen“. Gespeichert wird automatisch.
 */
class NoteEditActivity : BaseActivity(), TextToSpeech.OnInitListener {
    private var id = 0L
    private lateinit var field: EditText
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var deleted = false
    private var confirmDelete = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id = intent.getLongExtra("id", 0L)
        val existing = if (id != 0L) Notes.get(this, id) else null
        if (existing == null) id = System.currentTimeMillis()
        tts = TextToSpeech(this, this)

        screen(if (existing == null) "Neue Notiz" else "Notiz", scroll = false)
        field = Ui.input(this, "Hier schreiben oder 🎤 sprechen …").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = false
            gravity = Gravity.TOP or Gravity.START
            size(30f)
            setText(existing?.text ?: "")
            setSelection(text.length)
        }
        body.addView(field, Ui.lp(MATCH, 0, 1f, dp(6)))

        val r = Ui.row(this)
        r.addView(Ui.button(this, "🔊 Vorlesen", C.BLUE, 24f) { speak() }.apply { minHeight = dp(96) }, Ui.lp(0, WRAP, 1f, dp(4)))
        val del = Ui.button(this, "Löschen", C.RED, 24f) {}.apply { minHeight = dp(96) }
        del.setOnClickListener {
            if (!confirmDelete) {
                confirmDelete = true
                del.text = "Wirklich löschen?"
                del.background = Ui.pressable(this, C.RED, filled = true)
                del.setTextColor(android.graphics.Color.BLACK)
            } else {
                deleted = true
                Notes.delete(this, id)
                Phone.toast(this, "Notiz gelöscht")
                finish()
            }
        }
        r.addView(del, Ui.lp(0, WRAP, 1f, dp(4)))
        body.addView(r, Ui.lp())
        add(Ui.tile(this, R.drawable.ic_check, "Fertig", C.GREEN, labelSp = 26f, filled = true) { finish() }.view, dp(110))

        // Neue Notiz: Tastatur gleich öffnen
        if (existing == null) {
            field.requestFocus()
            window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
    }

    override fun onPause() {
        super.onPause()
        if (deleted) return
        val t = field.text.toString().trim()
        if (t.isEmpty()) Notes.delete(this, id)
        else if (Notes.get(this, id)?.text != t) Notes.put(this, Note(id, t, System.currentTimeMillis()))
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = if (Store.lang(this) == "tr") Locale.forLanguageTag("tr-TR") else Locale.GERMAN
            ttsReady = true
        }
    }

    private fun speak() {
        val t = field.text.toString()
        if (t.isBlank()) return
        if (ttsReady) tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "notiz")
        else Phone.toast(this, "Vorlesen ist gerade nicht möglich.")
    }
}
