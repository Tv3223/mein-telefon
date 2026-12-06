package de.meintelefon.app

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ResolveInfo
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.ImageView

/** Liste aller installierten Apps, groß dargestellt. Oben: Suche und zuletzt benutzte Apps. */
class AppsActivity : BaseActivity() {
    companion object {
        /** Eingebaute Apps: Name, Bild, Seite. */
        val BUILT_IN = listOf(
            Triple("Wetter", R.drawable.ic_weather, WeatherActivity::class.java),
            Triple("Rechner", R.drawable.ic_calc, CalcActivity::class.java),
            Triple("Notizen", R.drawable.ic_note, NotesActivity::class.java),
        )

        fun iconFor(cls: String) = BUILT_IN.firstOrNull { it.third.name == cls }?.second
    }

    private val pick get() = intent.getBooleanExtra("pick", false)
    private val entries = mutableListOf<Pair<String, View>>()
    private val sections = mutableListOf<View>()

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun build() {
        entries.clear(); sections.clear()
        screen(if (pick) "App auswählen" else "Apps")

        // Suchleiste: Liste filtert sich beim Tippen
        val search = Ui.input(this, "🔍 App suchen …")
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s.toString().trim().lowercase()
                entries.forEach { (name, v) -> v.visibility = if (q.isEmpty() || name.contains(q)) View.VISIBLE else View.GONE }
                // Während der Suche „Zuletzt benutzt“ ausblenden, damit nichts doppelt erscheint
                sections.forEach { it.visibility = if (q.isEmpty()) View.VISIBLE else View.GONE }
            }
        })
        add(search)

        val pm = packageManager
        @Suppress("DEPRECATION")
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }

        // Zuletzt benutzt
        if (!pick) {
            val byKey = apps.associateBy { "${it.activityInfo.packageName}/${it.activityInfo.name}" }
            val recent = Store.recentApps(this).mapNotNull { byKey[it] }
            if (recent.isNotEmpty()) {
                add(Ui.text(this, "Zuletzt benutzt", 22f, C.YELLOW, bold = true).apply { setPadding(0, dp(10), 0, 0) })
                sections += body.getChildAt(body.childCount - 1)
                recent.forEach { ri ->
                    add(appCard(ri, C.YELLOW))
                    sections += body.getChildAt(body.childCount - 1)
                }
                add(Ui.text(this, "Alle Apps", 22f, C.YELLOW, bold = true).apply { setPadding(0, dp(14), 0, 0) })
                sections += body.getChildAt(body.childCount - 1)
            }
        }

        // Eigene große Apps
        BUILT_IN.forEach { (label, icon, cls) ->
            val color = when (icon) { R.drawable.ic_weather -> C.BLUE; R.drawable.ic_note -> C.YELLOW; else -> C.ORANGE }
            add(Ui.iconButton(this, icon, label, color, 26f) {
                if (pick) {
                    setResult(RESULT_OK, Intent().putExtra("pkg", packageName).putExtra("cls", cls.name).putExtra("label", label))
                    finish()
                } else startActivity(Intent(this, cls))
            })
            entries += label.lowercase() to body.getChildAt(body.childCount - 1)
        }

        apps.forEach { ri ->
            val card = appCard(ri, C.CARD)
            add(card)
            entries += ri.loadLabel(pm).toString().lowercase() to card
        }
    }

    private fun appCard(ri: ResolveInfo, border: Int): View {
        val pm = packageManager
        val label = ri.loadLabel(pm).toString()
        val pkg = ri.activityInfo.packageName
        val cls = ri.activityInfo.name
        val card = Ui.card(this, border).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        card.addView(ImageView(this).apply { setImageDrawable(ri.loadIcon(pm)) }, Ui.lp(dp(60), dp(60)))
        card.addView(Ui.text(this, label, 26f, bold = true).apply { setPadding(dp(16), 0, 0, 0) }, Ui.lp(0, WRAP, 1f))
        card.setOnClickListener {
            if (pick) {
                setResult(RESULT_OK, Intent().putExtra("pkg", pkg).putExtra("cls", cls).putExtra("label", label))
                finish()
                return@setOnClickListener
            }
            Store.addRecentApp(this, pkg, cls)
            try {
                startActivity(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(ComponentName(pkg, cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
                Phone.toast(this, "Diese App lässt sich nicht öffnen.")
            }
        }
        return card
    }
}
