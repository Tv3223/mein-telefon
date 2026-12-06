package de.meintelefon.app

import android.content.ComponentName
import android.content.Intent
import android.view.Gravity
import android.widget.ImageView

/**
 * Startseite und Seite 2, 3, 4 einrichten.
 * Seite 1: jede der 6 Kacheln frei belegbar (eingebaute Funktion, App oder Kontakt).
 * Weitere Seiten: Apps (z. B. WhatsApp) und Kontakte als große Kacheln.
 */
class PageEditActivity : BaseActivity() {

    /** Welche Kachel der Startseite gerade neu belegt wird (-1 = keine). */
    private var choosing = -1

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun iconView(t: PageTile) = ImageView(this).apply {
        val own = if (t.pkg == packageName) AppsActivity.iconFor(t.cls) else null
        when {
            t.type == "fn" -> setImageResource(fnIcon(t.cls))
            t.type == "empty" -> setImageDrawable(null)
            own != null -> setImageResource(own)
            t.type == "app" -> try {
                setImageDrawable(packageManager.getActivityIcon(ComponentName(t.pkg, t.cls)))
            } catch (_: Exception) {
                setImageResource(R.drawable.ic_apps)
            }
            else -> setImageResource(R.drawable.ic_person)
        }
        if (t.type == "fn" || t.type == "contact") imageTintList = android.content.res.ColorStateList.valueOf(C.TEXT)
    }

    private fun fnIcon(key: String) = when (key) {
        "phone" -> R.drawable.ic_phone
        "sms" -> R.drawable.ic_message
        "camera" -> R.drawable.ic_camera
        "gallery" -> R.drawable.ic_gallery
        "alarm" -> R.drawable.ic_alarm
        "weather" -> R.drawable.ic_weather
        "calc" -> R.drawable.ic_calc
        "contacts" -> R.drawable.ic_person
        else -> R.drawable.ic_apps
    }

    /** Auswahl: was soll auf Kachel [slot] der Startseite liegen? */
    private fun chooser(slot: Int) {
        screen("Kachel ${slot + 1} belegen")
        heading("Eingebaute Funktion")
        Store.FUNCTIONS.forEach { (key, label) ->
            add(Ui.iconButton(this, fnIcon(key), label, C.BLUE, 24f) { setMain(slot, PageTile("fn", label, cls = key)) })
        }
        heading("Anderes")
        add(Ui.button(this, "Eine App auswählen …", C.GREEN, 22f) {
            startActivityForResult(Intent(this, AppsActivity::class.java).putExtra("pick", true), 300 + slot)
        })
        add(Ui.button(this, "Einen Kontakt (direkt anrufen) …", C.TEAL, 22f) {
            startActivityForResult(Intent(this, ContactsActivity::class.java).putExtra("pick", true), 400 + slot)
        })
        add(Ui.button(this, "Kachel leer lassen", C.GREY, 22f) { setMain(slot, PageTile("empty", "")) })
        add(Ui.button(this, "Abbrechen", C.GREY, 22f) { choosing = -1; build() })
    }

    private fun setMain(slot: Int, t: PageTile) {
        val main = Store.mainTiles(this)
        while (main.size < Store.MAX_TILES) main.add(PageTile("empty", ""))
        main[slot] = t
        Store.saveMainTiles(this, main)
        choosing = -1
        build()
    }

    private fun build() {
        if (choosing >= 0) { chooser(choosing); return }
        screen("Seiten einrichten")
        add(Ui.text(this,
            "Jede Kachel der Startseite kann frei belegt werden. Auf weiteren Seiten können Apps und Kontakte liegen " +
                "(höchstens ${Store.MAX_TILES} pro Seite). Auf der Startseite wechselt man mit dem Pfeil oder durch Wischen.", 20f, C.MUTED))

        heading("Seite 1 (Startseite)")
        val main = Store.mainTiles(this)
        while (main.size < Store.MAX_TILES) main.add(PageTile("empty", ""))
        main.forEachIndexed { i, t ->
            val card = Ui.card(this)
            val top = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
            top.addView(iconView(t), Ui.lp(dp(52), dp(52)))
            top.addView(Ui.text(this, "${i + 1}. " + (if (t.type == "empty") "(leer)" else t.label), 26f, bold = true)
                .apply { setPadding(dp(12), 0, 0, 0) }, Ui.lp(0, WRAP, 1f))
            card.addView(top, Ui.lp())
            val r = Ui.row(this)
            if (i > 0) r.addView(Ui.button(this, "▲ Nach vorne", C.GREY, 18f) {
                main.add(i - 1, main.removeAt(i)); Store.saveMainTiles(this, main); build()
            }, Ui.lp(0, WRAP, 1f, dp(4)))
            r.addView(Ui.button(this, "Ändern", C.BLUE, 18f) { choosing = i; build() }, Ui.lp(0, WRAP, 1f, dp(4)))
            card.addView(r, Ui.lp())
            add(card)
        }
        add(Ui.button(this, "Startseite zurücksetzen", C.GREY, 18f) { Store.resetMainTiles(this); build() })

        val pages = Store.pages(this)
        pages.forEachIndexed { pi, tiles ->
            heading("Seite ${pi + 2}")
            if (tiles.isEmpty()) add(Ui.text(this, "Noch leer.", 22f))
            tiles.forEachIndexed { ti, t ->
                val card = Ui.card(this)
                val top = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
                top.addView(iconView(t), Ui.lp(dp(52), dp(52)))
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
        when (requestCode / 100) {
            3 -> { setMain(requestCode % 100, appTile(data)); return }
            4 -> { setMain(requestCode % 100, PageTile("contact", data.getStringExtra("name") ?: "", number = data.getStringExtra("number") ?: "")); return }
        }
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

    private fun appTile(data: Intent) =
        PageTile("app", data.getStringExtra("label") ?: "", data.getStringExtra("pkg") ?: "", data.getStringExtra("cls") ?: "")
}
