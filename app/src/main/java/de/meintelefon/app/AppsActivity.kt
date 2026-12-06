package de.meintelefon.app

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView

/** Liste aller installierten Apps, groß dargestellt. */
class AppsActivity : BaseActivity() {
    companion object {
        /** Eingebaute Apps: Name, Bild, Seite. */
        val BUILT_IN = listOf(
            Triple("Wetter", R.drawable.ic_weather, WeatherActivity::class.java),
            Triple("Rechner", R.drawable.ic_calc, CalcActivity::class.java),
        )

        fun iconFor(cls: String) = BUILT_IN.firstOrNull { it.third.name == cls }?.second
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pick = intent.getBooleanExtra("pick", false)
        screen(if (pick) "App auswählen" else "Apps")

        // Suchleiste: Liste filtert sich beim Tippen
        val entries = mutableListOf<Pair<String, android.view.View>>()
        val search = Ui.input(this, "🔍 App suchen …")
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                val q = s.toString().trim().lowercase()
                entries.forEach { (name, v) -> v.visibility = if (q.isEmpty() || name.contains(q)) android.view.View.VISIBLE else android.view.View.GONE }
            }
        })
        add(search)

        // Eigene große Apps zuerst
        BUILT_IN.forEach { (label, icon, cls) ->
            val color = if (icon == R.drawable.ic_weather) C.BLUE else C.ORANGE
            add(Ui.iconButton(this, icon, label, color, 26f) {
                if (pick) {
                    setResult(RESULT_OK, Intent().putExtra("pkg", packageName).putExtra("cls", cls.name).putExtra("label", label))
                    finish()
                } else startActivity(Intent(this, cls))
            })
            entries += label.lowercase() to body.getChildAt(body.childCount - 1)
        }
        val pm = packageManager
        @Suppress("DEPRECATION")
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }

        apps.forEach { ri ->
            val card = Ui.card(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            card.addView(ImageView(this).apply { setImageDrawable(ri.loadIcon(pm)) }, Ui.lp(dp(60), dp(60)))
            card.addView(
                Ui.text(this, ri.loadLabel(pm), 26f, bold = true).apply { setPadding(dp(16), 0, 0, 0) },
                Ui.lp(0, WRAP, 1f)
            )
            card.setOnClickListener {
                if (pick) {
                    setResult(
                        RESULT_OK, Intent().putExtra("pkg", ri.activityInfo.packageName)
                            .putExtra("cls", ri.activityInfo.name).putExtra("label", ri.loadLabel(pm).toString())
                    )
                    finish()
                    return@setOnClickListener
                }
                startActivity(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(ComponentName(ri.activityInfo.packageName, ri.activityInfo.name))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            add(card)
            entries += ri.loadLabel(pm).toString().lowercase() to card
        }
    }
}
