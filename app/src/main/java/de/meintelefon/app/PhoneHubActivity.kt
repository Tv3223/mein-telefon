package de.meintelefon.app

/** Telefon-Menü: Kontakte, Nummer wählen, Kontakt speichern, Anrufliste + letzte Anrufe. */
class PhoneHubActivity : BaseActivity() {

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun build() {
        screen("Telefon")
        add(Ui.iconButton(this, R.drawable.ic_person, "Kontakte", C.ORANGE) { open(ContactsActivity::class.java) })
        add(Ui.iconButton(this, R.drawable.ic_keypad, "Nummer wählen", C.GREEN) { open(DialerActivity::class.java) })
        add(Ui.iconButton(this, R.drawable.ic_contact_add, "Kontakt speichern", C.TEAL) { open(ContactEditActivity::class.java) })
        val missed = CallLogs.missed(this)
        add(Ui.iconButton(
            this, R.drawable.ic_history,
            if (missed > 0) "Anrufliste\n($missed verpasst)" else "Anrufliste",
            if (missed > 0) C.RED else C.GREY
        ) { open(CallLogActivity::class.java) })

        val recent = CallLogs.recent(this, 5)
        if (recent.isNotEmpty()) heading("Letzte Anrufe – antippen zum Zurückrufen")
        recent.forEach { e -> add(CallLogActivity.card(this, e)) }
    }
}
