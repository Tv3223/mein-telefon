package de.meintelefon.app

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.widget.LinearLayout

/** Kontakte: suchen, anrufen, SMS, ändern – oder einen Kontakt auswählen. */
class ContactsActivity : BaseActivity() {

    private val pick get() = intent.getBooleanExtra("pick", false)
    private var all = listOf<ContactEntry>()
    private var query = ""
    private lateinit var listBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        screen(if (pick) "Kontakt auswählen" else "Kontakte")
        if (!Phone.has(this, Manifest.permission.READ_CONTACTS)) {
            add(Ui.text(this, "Kein Zugriff auf die Kontakte.\nBitte in den Einstellungen die Berechtigungen erteilen.", 24f))
            return
        }
        if (!pick) {
            add(Ui.iconButton(this, R.drawable.ic_contact_add, "Kontakt speichern", C.TEAL, 26f) {
                open(ContactEditActivity::class.java)
            })
        }
        val search = Ui.input(this, "🔍 Name suchen …").apply {
            size(28f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString() ?: ""
                    show()
                }
            })
        }
        add(search)
        listBox = Ui.col(this)
        body.addView(listBox, Ui.lp())
    }

    override fun onResume() {
        super.onResume()
        if (!::listBox.isInitialized) return
        all = Contacts.list(this)
        show()
    }

    private fun show() {
        listBox.removeAllViews()
        val q = query.trim()
        val digits = q.filter { it.isDigit() }
        val filtered = all.filter { e ->
            e.name.contains(q, ignoreCase = true) ||
                (digits.isNotEmpty() && e.number.filter { c -> c.isDigit() }.contains(digits))
        }
        if (filtered.isEmpty()) listBox.addView(Ui.text(this, "Keine Kontakte gefunden.", 24f), Ui.lp())
        filtered.take(300).forEach { e ->
            val card = Ui.card(this)
            card.addView(Ui.text(this, e.name, 32f, bold = true))
            card.addView(Ui.text(this, e.number, 24f, C.MUTED))
            if (pick) {
                card.setOnClickListener {
                    setResult(RESULT_OK, Intent().putExtra("name", e.name).putExtra("number", e.number))
                    finish()
                }
            } else {
                val r = Ui.row(this)
                r.addView(Ui.tile(this, R.drawable.ic_phone, "Anrufen", C.GREEN, labelSp = 22f) {
                    Phone.call(this, e.number)
                }.view, Ui.lp(0, dp(120), 1f, dp(4)))
                r.addView(Ui.tile(this, R.drawable.ic_message, "SMS", C.BLUE, labelSp = 22f) {
                    startActivity(Intent(this, ThreadActivity::class.java).putExtra("address", e.number))
                }.view, Ui.lp(0, dp(120), 1f, dp(4)))
                r.addView(Ui.tile(this, R.drawable.ic_edit, "Ändern", C.GREY, labelSp = 22f) {
                    startActivity(
                        Intent(this, ContactEditActivity::class.java)
                            .putExtra("contactId", e.contactId).putExtra("rawId", e.rawId).putExtra("dataId", e.dataId)
                            .putExtra("name", e.name).putExtra("number", e.number)
                    )
                }.view, Ui.lp(0, dp(120), 1f, dp(4)))
                card.addView(r, Ui.lp().apply { topMargin = dp(10) })
            }
            listBox.addView(card, Ui.lp(MATCH, WRAP, 0f, dp(6)))
        }
    }
}
