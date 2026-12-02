package de.meintelefon.app

import android.content.ComponentName
import android.content.Intent
import android.view.Gravity
import android.widget.ImageView

/** Seite 2, 3, 4 einrichten: Apps (z. B. WhatsApp) und Kontakte als große Kacheln. */
class PageEditActivity : BaseActivity() {

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun build() {
        screen("Seiten einrichten")
        add(Ui.text(this,
            "Seite 1 ist fest. Auf weiteren Seiten können Apps und Kontakte liegen (höchstens ${Store.MAX_TILES} pro Seite). " +
                "Auf der Startseite wechselt man mit dem Pfeil oder durch Wischen.", 20f, C.MUTED))

        val pages = Store.pages(this)
        pages.forEachIndexed { pi, tiles ->
            heading("Seite ${pi + 2}")
            if (tiles.isEmpty()) add(Ui.text(this, "Noch leer.", 22f))
            tiles.forEachIndexed { ti, t ->
                val card = Ui.card(this)
                val top = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
                top.addView(ImageView(this).apply {
                    val own = if (t.pkg == packageName) AppsActivity.iconFor(t.cls) else null
                    if (own != null) {
                        setImageResource(own)
                    } else if (t.type == "app") {
                        try {
                            setImageDrawable(packageManager.getActivityIcon(ComponentName(t.pkg, t.cls)))
                        } catch (_: Exception) {
                            setImageResource(R.drawable.ic_apps)
                        }
                    } else setImageResource(R.drawable.ic_person)
                }, Ui.lp(dp(52), dp(52)))
                top.addView(Ui.text(this, t.label, 26f, bold = true).apply { setPadding(dp(12), 0, 0, 0) }, Ui.lp(0, WRAP, 1f))
                card.addView(top, Ui.lp())
                val r = Ui.row(this)
                if (ti > 0) r.addView(Ui.button(this, "▲ Nach vorne", C.GREY, 18f) {
                    tiles.add(ti - 1, tiles.removeAt(ti)); Store.savePages(this, pages); build()
                }, Ui.lp(0, WRAP, 1f, dp(4)))
                r.addView(Ui.button(this, "Entfernen", C.RED, 18f) {
                    tiles.removeAt(ti); Store.savePages(this, pages); build()
                }, Ui.lp(0, WRAP, 1f, dp(4)))
                card.addView(r, Ui.lp())
                add(card)
            }
            if (tiles.size < Store.MAX_TILES) {
                val r = Ui.row(this)
                r.addView(Ui.button(this, "+ App", C.BLUE, 22f) {
                    startActivityForResult(Intent(this, AppsActivity::class.java).putExtra("pick", true), 100 + pi)
                }, Ui.lp(0, WRAP, 1f, dp(4)))
                r.addView(Ui.button(this, "+ Kontakt", C.TEAL, 22f) {
                    startActivityForResult(Intent(this, ContactsActivity::class.java).putExtra("pick", true), 200 + pi)
                }, Ui.lp(0, WRAP, 1f, dp(4)))
                body.addView(r, Ui.lp())
            }
            add(Ui.button(this, "Seite ${pi + 2} löschen", C.GREY, 18f) {
                pages.removeAt(pi); Store.savePages(this, pages); build()
            })
        }

        if (pages.size < Store.MAX_PAGES) {
            heading("")
            add(Ui.button(this, "+ Neue Seite", C.GREEN, 24f) {
                pages.add(mutableListOf()); Store.savePages(this, pages); build()
            })
        }
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        val pages = Store.pages(this)
        val pi = requestCode % 100
        val page = pages.getOrNull(pi) ?: return
        if (page.size >= Store.MAX_TILES) return
        when (requestCode / 100) {
            1 -> page.add(
                PageTile("app", data.getStringExtra("label") ?: "", data.getStringExtra("pkg") ?: "", data.getStringExtra("cls") ?: "")
            )
            2 -> page.add(PageTile("contact", data.getStringExtra("name") ?: "", number = data.getStringExtra("number") ?: ""))
        }
        Store.savePages(this, pages)
    }
}
