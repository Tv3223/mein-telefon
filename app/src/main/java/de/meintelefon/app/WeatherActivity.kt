package de.meintelefon.app

import android.os.Bundle
import android.view.Gravity
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** Wetter in groß: jetzt, die nächsten Stunden, die nächsten Tage. */
class WeatherActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        screen("Wetter")
        if (Weather.place(this).isEmpty()) {
            add(Ui.text(this, "Es ist noch kein Ort eingestellt.\n\nBitte in den Einstellungen unter „Wetter“ den Ort eintragen.", 26f))
            return
        }
        add(Ui.text(this, "Wird geladen …", 28f))
        Weather.forecast(this) { j -> if (!isFinishing) show(j) }
    }

    private fun show(j: JSONObject?) {
        screen("Wetter")
        if (j == null) {
            add(Ui.text(this, "Keine Wetterdaten.\nBitte Internet prüfen.", 28f))
            return
        }
        add(Ui.text(this, Weather.place(this).substringBefore(","), 30f, C.YELLOW, bold = true).apply { gravity = Gravity.CENTER })

        // Jetzt
        val cur = j.getJSONObject("current")
        val code = cur.getInt("weather_code")
        add(Ui.text(this, Weather.symbol(code), 80f).apply { gravity = Gravity.CENTER })
        add(Ui.text(this, "${Math.round(cur.getDouble("temperature_2m"))}°", 110f, bold = true).apply {
            gravity = Gravity.CENTER; includeFontPadding = false
        })
        add(Ui.text(this, Weather.describe(code), 34f, bold = true).apply { gravity = Gravity.CENTER })
        add(Ui.text(this, "Gefühlt ${Math.round(cur.getDouble("apparent_temperature"))}°", 26f, C.MUTED).apply { gravity = Gravity.CENTER })

        val daily = j.getJSONObject("daily")
        val max = daily.getJSONArray("temperature_2m_max")
        val min = daily.getJSONArray("temperature_2m_min")
        val rain = daily.optJSONArray("precipitation_probability_max")
        add(Ui.text(this, "Heute: ${Math.round(min.getDouble(0))}° bis ${Math.round(max.getDouble(0))}°" +
            (rain?.let { "\nRegen: ${it.optInt(0)} %" } ?: ""), 28f).apply { gravity = Gravity.CENTER })

        // Nächste Stunden (alle 2 Stunden, 4 Werte)
        heading("Die nächsten Stunden")
        val hourly = j.getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val temps = hourly.getJSONArray("temperature_2m")
        val codes = hourly.getJSONArray("weather_code")
        val nowHour = SimpleDateFormat("yyyy-MM-dd'T'HH", Locale.US).format(Calendar.getInstance().time)
        var start = 0
        for (i in 0 until times.length()) if (times.getString(i).startsWith(nowHour)) { start = i; break }
        val row = Ui.row(this)
        for (k in 1..4) {
            val i = start + k * 2
            if (i >= times.length()) break
            val col = Ui.card(this).apply { gravity = Gravity.CENTER_HORIZONTAL }
            col.addView(Ui.text(this, times.getString(i).substring(11, 13) + " Uhr", 20f, C.MUTED).apply { gravity = Gravity.CENTER })
            col.addView(Ui.text(this, Weather.symbol(codes.getInt(i)), 30f).apply { gravity = Gravity.CENTER })
            col.addView(Ui.text(this, "${Math.round(temps.getDouble(i))}°", 30f, bold = true).apply { gravity = Gravity.CENTER })
            row.addView(col, Ui.lp(0, WRAP, 1f, dp(3)))
        }
        body.addView(row, Ui.lp())

        // Nächste Tage
        heading("Die nächsten Tage")
        val days = daily.getJSONArray("time")
        val dcodes = daily.getJSONArray("weather_code")
        val inFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val outFmt = SimpleDateFormat("EEEE", Locale.GERMAN)
        for (i in 1 until days.length()) {
            val name = try { outFmt.format(inFmt.parse(days.getString(i))!!) } catch (_: Exception) { days.getString(i) }
            val card = Ui.card(this)
            val r = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
            r.addView(Ui.text(this, if (i == 1) "Morgen" else name, 28f, bold = true), Ui.lp(0, WRAP, 1f))
            r.addView(Ui.text(this, Weather.symbol(dcodes.getInt(i)), 34f), Ui.lp(WRAP, WRAP).apply { rightMargin = dp(12) })
            r.addView(Ui.text(this, "${Math.round(min.getDouble(i))}° / ${Math.round(max.getDouble(i))}°", 28f, bold = true), Ui.lp(WRAP, WRAP))
            card.addView(r, Ui.lp())
            add(card)
        }
        val t = Weather.fullTime(this)
        if (t > 0) add(Ui.text(this, "Stand: " + Phone.time(t), 18f, C.MUTED))
    }
}
