package de.meintelefon.app

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone as P
import android.provider.ContactsContract.CommonDataKinds.StructuredName as N
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import android.text.InputType

/** Ein Kontakt in der Liste: Name, Nummer und die Kennungen zum Ändern/Löschen. */
data class ContactEntry(
    val name: String, val number: String,
    val contactId: Long, val rawId: Long, val dataId: Long, val account: String?,
)

/**
 * Große Seite zum Speichern oder Ändern eines Kontakts.
 * Neu: extra "number" (optional). Ändern: extras "contactId", "rawId", "dataId", "name", "number".
 */
class ContactEditActivity : BaseActivity() {

    private val contactId get() = intent.getLongExtra("contactId", -1)
    private val editing get() = contactId >= 0
    private var confirmDelete = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        build()
    }

    private fun build() {
        screen(if (editing) "Kontakt ändern" else "Kontakt speichern")

        add(Ui.text(this, "Name", 26f, C.YELLOW, bold = true))
        val name = Ui.input(this, "z. B. Ahmet").apply {
            size(32f)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setText(intent.getStringExtra("name") ?: "")
        }
        add(name)

        add(Ui.text(this, "Telefonnummer", 26f, C.YELLOW, bold = true).apply { setPadding(0, dp(12), 0, 0) })
        val number = Ui.input(this, "z. B. 0170 1234567", phone = true).apply {
            size(32f)
            setText(intent.getStringExtra("number") ?: "")
        }
        add(number)

        add(Ui.tile(this, R.drawable.ic_check, "Speichern", C.GREEN, labelSp = 30f, filled = true) {
            save(name.text.toString().trim(), number.text.toString().trim())
        }.view, dp(140))
        add(Ui.button(this, "Abbrechen", C.GREY, 24f) { finish() })

        if (editing) {
            heading("Kontakt löschen")
            if (!confirmDelete) {
                add(Ui.iconButton(this, R.drawable.ic_trash, "Löschen", C.RED, 26f) { confirmDelete = true; build() })
            } else {
                add(Ui.text(this, "Wirklich löschen? Das kann nicht rückgängig gemacht werden.", 24f, C.RED, bold = true))
                val r = Ui.row(this)
                r.addView(Ui.button(this, "Ja, löschen", C.RED, 24f) { delete() }.apply {
                    background = Ui.pressable(this@ContactEditActivity, C.RED, filled = true)
                    setTextColor(android.graphics.Color.BLACK)
                }, Ui.lp(0, WRAP, 1f, dp(4)))
                r.addView(Ui.button(this, "Nein", C.GREY, 24f) { confirmDelete = false; build() }, Ui.lp(0, WRAP, 1f, dp(4)))
                body.addView(r, Ui.lp())
            }
        }
        if (!editing) name.requestFocus()
    }

    private fun save(name: String, number: String) {
        if (name.isEmpty() || number.isEmpty()) {
            Phone.toast(this, "Bitte Name und Telefonnummer eingeben.")
            return
        }
        if (!Phone.has(this, Manifest.permission.WRITE_CONTACTS)) {
            requestPermissions(arrayOf(Manifest.permission.WRITE_CONTACTS), 1)
            return
        }
        try {
            if (editing) {
                Contacts.update(this, intent.getLongExtra("rawId", -1), intent.getLongExtra("dataId", -1), name, number)
                Phone.toast(this, "Geändert.")
            } else {
                val where = Contacts.insert(this, name, number)
                Phone.toast(this, "$name wurde gespeichert ($where).")
            }
            setResult(RESULT_OK, Intent().putExtra("name", name).putExtra("number", number))
            finish()
        } catch (e: Exception) {
            Phone.toast(this, "Speichern hat nicht geklappt.")
        }
    }

    private fun delete() {
        try {
            contentResolver.delete(ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId), null, null)
            Phone.toast(this, "Kontakt gelöscht.")
            finish()
        } catch (e: Exception) {
            Phone.toast(this, "Löschen hat nicht geklappt.")
        }
    }
}

object Contacts {

    /**
     * Das Google-Konto, in dem die meisten Kontakte liegen – dort werden neue Kontakte gespeichert,
     * damit sie gesichert sind und auf einem neuen Handy wieder da sind.
     */
    fun googleAccount(c: Context): String? = try {
        val counts = HashMap<String, Int>()
        c.contentResolver.query(
            RawContacts.CONTENT_URI, arrayOf(RawContacts.ACCOUNT_NAME),
            "${RawContacts.ACCOUNT_TYPE}=? AND ${RawContacts.DELETED}=0", arrayOf("com.google"), null
        )?.use { while (it.moveToNext()) it.getString(0)?.let { n -> counts[n] = (counts[n] ?: 0) + 1 } }
        counts.maxByOrNull { it.value }?.key
    } catch (_: Exception) {
        null
    }

    /** Speichert den Kontakt und sagt, wo: „im Google-Konto“ oder „nur auf dem Handy“. */
    fun insert(c: Context, name: String, number: String): String {
        val account = googleAccount(c)
        val ops = arrayListOf(
            ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_TYPE, if (account != null) "com.google" else null)
                .withValue(RawContacts.ACCOUNT_NAME, account)
                .build(),
            ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                .withValue(Data.MIMETYPE, N.CONTENT_ITEM_TYPE)
                .withValue(N.DISPLAY_NAME, name)
                .build(),
            ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                .withValue(Data.MIMETYPE, P.CONTENT_ITEM_TYPE)
                .withValue(P.NUMBER, number)
                .withValue(P.TYPE, P.TYPE_MOBILE)
                .build(),
        )
        c.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        return if (account != null) "im Google-Konto" else "nur auf dem Handy"
    }

    fun update(c: Context, rawId: Long, dataId: Long, name: String, number: String) {
        val ops = arrayListOf(
            // Name: Einzelteile leeren, damit Android den neuen Namen sauber übernimmt
            ContentProviderOperation.newUpdate(Data.CONTENT_URI)
                .withSelection("${Data.RAW_CONTACT_ID}=? AND ${Data.MIMETYPE}=?", arrayOf(rawId.toString(), N.CONTENT_ITEM_TYPE))
                .withValue(N.DISPLAY_NAME, name)
                .withValue(N.GIVEN_NAME, null)
                .withValue(N.FAMILY_NAME, null)
                .withValue(N.MIDDLE_NAME, null)
                .withValue(N.PREFIX, null)
                .withValue(N.SUFFIX, null)
                .build(),
            ContentProviderOperation.newUpdate(Data.CONTENT_URI)
                .withSelection("${Data._ID}=?", arrayOf(dataId.toString()))
                .withValue(P.NUMBER, number)
                .build(),
        )
        c.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
    }

    fun list(c: Context): List<ContactEntry> {
        val seen = HashSet<String>()
        val out = ArrayList<ContactEntry>()
        try {
            c.contentResolver.query(
                P.CONTENT_URI,
                arrayOf(P.DISPLAY_NAME, P.NUMBER, P.CONTACT_ID, P.RAW_CONTACT_ID, P._ID),
                null, null, "${P.DISPLAY_NAME} COLLATE LOCALIZED ASC"
            )?.use {
                while (it.moveToNext()) {
                    val name = it.getString(0) ?: continue
                    val number = it.getString(1) ?: continue
                    val key = name + "|" + number.filter { ch -> ch.isDigit() }.takeLast(9)
                    if (seen.add(key)) out.add(ContactEntry(name, number, it.getLong(2), it.getLong(3), it.getLong(4), null))
                }
            }
        } catch (_: Exception) {
        }
        return out
    }
}
