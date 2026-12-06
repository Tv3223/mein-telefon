package de.meintelefon.app

import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.View

/**
 * Seiten einrichten – so, wie sie auf der Startseite aussehen:
 * oben die Seiten zum Umschalten, darunter die 6 Kacheln als Vorschau.
 * Kachel antippen → neu belegen, tauschen oder leeren.
 */
class PageEditActivity : BaseActivity() {

    private var page = 0          // 0 = Startseite, 1.. = weitere Seiten
    private var choosing = -1     // Kachel, die gerade neu belegt wird
    private var swapFrom = -1     // Kachel, die gerade getauscht wird

    override fun onResume() {
        super.onResume()
        build()
    }

    @Deprecated("Activity API")
    override fun onBackPressed() {
        when {
            choosing >= 0 -> { choosing = -1; build() }
            swapFrom >= 0 -> { swapFrom = -1; build() }
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    // ---------- Daten ----------

    private fun tiles(p: Int): MutableList<PageTile> {
        val l = if (p == 0) Store.mainTiles(this) else Store.pages(this).getOrNull(p - 1) ?: mutableListOf()
        while (l.size < Store.MAX_TILES) l.add(PageTile("empty", ""))
        return l
    }

    private fun save(p: Int, l: List<PageTile>) {
        if (p == 0) Store.saveMainTiles(this, l)
        else {
            val pages = Store.pages(this)
            if (p - 1 < pages.size) { pages[p - 1] = l.toMutableList(); Store.savePages(this, pages) }
        }
    }

    private fun setTile(slot: Int, t: PageTile) {
        val l = tiles(page); l[slot] = t; save(page, l)
        choosing = -1
        build()
    }

    // ---------- Aussehen einer Kachel ----------

    private fun fnIcon(key: String) = when (key) {
        "phone" -> R.drawable.ic_phone
        "sms" -> R.drawable.ic_message
        "camera" -> R.drawable.ic_camera
        "gallery" -> R.drawable.ic_gallery
        "alarm" -> R.drawable.ic_alarm
        "weather" -> R.drawable.ic_weather
        "calc" -> R.drawable.ic_calc
        "contacts" -> R.drawable.ic_person
        "notes" -> R.drawable.ic_note
        else -> R.drawable.ic_apps
    }

    private fun fnColor(key: String) = when (key) {
        "phone" -> C.GREEN
        "sms", "weather" -> C.BLUE
        "camera", "calc" -> C.ORANGE
        "gallery", "contacts" -> C.TEAL
        "alarm" -> C.PURPLE
        "notes" -> C.YELLOW
        else -> C.GREY
    }

    /** Vorschau-Kachel, genau wie auf der Startseite. */
    private fun preview(t: PageTile, slot: Int): View {
        val filled = Store.filled(this)
        val click = { onTile(slot) }
        val tile = when (t.type) {
            "fn" -> Ui.tile(this, fnIcon(t.cls), t.label, fnColor(t.cls), labelSp = 18f, filled = filled, onClick = click)
            "contact" -> Ui.tile(this, R.drawable.ic_person, t.label, C.TEAL, labelSp = 18f, filled = filled, onClick = click)
            "app" -> {
                val own = if (t.pkg == packageName) AppsActivity.iconFor(t.cls) else null
                if (own != null) Ui.tile(this, own, t.label, if (own == R.drawable.ic_weather) C.BLUE else C.ORANGE,
                    labelSp = 18f, filled = filled, onClick = click)
                else {
                    val d = try { packageManager.getActivityIcon(ComponentName(t.pkg, t.cls)) } catch (_: Exception) { null }
                    Ui.tile(this, R.drawable.ic_apps, t.label, C.CARD, d, labelSp = 18f, filled = filled, onClick = click)
                }
            }
            else -> Ui.tile(this, R.drawable.ic_contact_add, "Frei", 0xFF5A5A5A.toInt(), labelSp = 18f, onClick = click)
        }
        // Beim Tauschen: gewählte Kachel gelb umranden
        if (slot == swapFrom) tile.shape.setStroke(dp(6), C.YELLOW)
        return tile.view
    }

    private fun onTile(slot: Int) {
        if (swapFrom >= 0) {
            if (slot != swapFrom) {
                val l = tiles(page)
                val a = l[swapFrom]; l[swapFrom] = l[slot]; l[slot] = a
                save(page, l)
            }
            swapFrom = -1
            build()
        } else {
            choosing = slot
            build()
        }
    }

    // ---------- Hauptansicht ----------

    private fun build() {
        if (choosing >= 0) { chooser(choosing); return }
        val pages = Store.pages(this)
        if (page > pages.size) page = 0
        screen("Seiten einrichten", scroll = false)

        // Seiten-Auswahl
        val tabs = Ui.row(this)
        for (p in 0..pages.size) {
            val sel = p == page
            tabs.addView(Ui.button(this, if (p == 0) "Start" else "Seite ${p + 1}", if (sel) C.BLUE else C.GREY, 18f) {
                page = p; swapFrom = -1; build()
            }.apply {
                minHeight = dp(64)
                if (sel) { background = Ui.pressable(this@PageEditActivity, C.BLUE, filled = true); setTextColor(Color.BLACK) }
            }, Ui.lp(0, WRAP, 1f, dp(3)))
        }
        if (pages.size < Store.MAX_PAGES) {
            tabs.addView(Ui.button(this, "+", C.GREEN, 26f) {
                pages.add(MutableList(Store.MAX_TILES) { PageTile("empty", "") })
                Store.savePages(this, pages); page = pages.size; build()
            }.apply { minHeight = dp(64) }, Ui.lp(dp(64), WRAP, 0f, dp(3)))
        }
        body.addView(tabs, Ui.lp())

        // Hinweis
        val hint = if (swapFrom >= 0) "Jetzt die Kachel antippen, mit der getauscht werden soll."
        else "Kachel antippen, um sie zu ändern."
        add(Ui.text(this, hint, 20f, if (swapFrom >= 0) C.YELLOW else C.MUTED, bold = swapFrom >= 0).apply { gravity = Gravity.CENTER })

        // Vorschau: 3 Reihen à 2 Kacheln
        val l = tiles(page)
        val grid = Ui.col(this)
        for (row in 0 until 3) {
            val r = Ui.row(this)
            for (col in 0 until 2) {
                val slot = row * 2 + col
                r.addView(preview(l[slot], slot), Ui.lp(0, MATCH, 1f, dp(5)))
            }
            grid.addView(r, Ui.lp(MATCH, 0, 1f))
        }
        body.addView(grid, Ui.lp(MATCH, 0, 1f))

        // Unten: zurücksetzen bzw. Seite löschen
        if (swapFrom >= 0) {
            add(Ui.button(this, "Tauschen abbrechen", C.GREY, 20f) { swapFrom = -1; build() }.apply { minHeight = dp(64) })
        } else if (page == 0) {
            add(Ui.button(this, "Startseite zurücksetzen", C.GREY, 18f) { Store.resetMainTiles(this); build() }.apply { minHeight = dp(64) })
        } else {
            add(Ui.button(this, "Seite ${page + 1} löschen", C.RED, 18f) {
                pages.removeAt(page - 1); Store.savePages(this, pages); page -= 1; build()
            }.apply { minHeight = dp(64) })
        }
    }

    // ---------- Auswahl für eine Kachel ----------

    private fun chooser(slot: Int) {
        screen("Kachel ${slot + 1} belegen")
        add(Ui.button(this, "⇄ Mit anderer Kachel tauschen", C.YELLOW, 22f) { swapFrom = slot; choosing = -1; build() })

        heading("Eingebaute Funktion")
        Store.FUNCTIONS.forEach { (key, label) ->
            add(Ui.iconButton(this, fnIcon(key), label, fnColor(key), 24f) { setTile(slot, PageTile("fn", label, cls = key)) })
        }
        heading("Anderes")
        add(Ui.button(this, "Eine App auswählen …", C.GREEN, 22f) {
            startActivityForResult(Intent(this, AppsActivity::class.java).putExtra("pick", true), 3000 + page * 10 + slot)
        })
        add(Ui.button(this, "Einen Kontakt (direkt anrufen) …", C.TEAL, 22f) {
            startActivityForResult(Intent(this, ContactsActivity::class.java).putExtra("pick", true), 4000 + page * 10 + slot)
        })
        add(Ui.button(this, "Kachel leeren", C.RED, 22f) { setTile(slot, PageTile("empty", "")) })
        add(Ui.button(this, "Abbrechen", C.GREY, 22f) { choosing = -1; build() })
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        page = (requestCode % 1000) / 10
        val slot = requestCode % 10
        val t = when (requestCode / 1000) {
            3 -> PageTile("app", data.getStringExtra("label") ?: "", data.getStringExtra("pkg") ?: "", data.getStringExtra("cls") ?: "")
            4 -> PageTile("contact", data.getStringExtra("name") ?: "", number = data.getStringExtra("number") ?: "")
            else -> return
        }
        setTile(slot, t)
    }
}
