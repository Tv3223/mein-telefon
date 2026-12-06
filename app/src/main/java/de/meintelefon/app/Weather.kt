package de.meintelefon.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.telephony.TelephonyManager
import android.view.View
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Aktuelle Temperatur über Open-Meteo (kostenlos, ohne Konto).
 * Der Ort wird einmal in den Einstellungen eingetragen; es wird kein GPS benutzt.
 */
object Weather {
    data class Now(val temp: Double, val code: Int, val time: Long)

    private fun p(c: Context) = c.getSharedPreferences("wetter", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var loading = false

    fun place(c: Context): String = p(c).getString("name", "") ?: ""

    fun cached(c: Context): Now? {
        val t = p(c).getLong("time", 0)
        if (t == 0L) return null
        return Now(p(c).getFloat("temp", 0f).toDouble(), p(c).getInt("code", 0), t)
    }

    /** Lädt neu, wenn die letzten Daten älter als 30 Minuten sind. */
    fun refresh(c: Context, done: () -> Unit) {
        val prefs = p(c)
        if (!prefs.contains("lat") || loading) return
        if (System.currentTimeMillis() - prefs.getLong("time", 0) < 30 * 60_000L) return
        val lat = prefs.getFloat("lat", 0f)
        val lon = prefs.getFloat("lon", 0f)
        loading = true
        thread {
            try {
                val url = String.format(
                    Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.3f&longitude=%.3f&current=temperature_2m,weather_code&timezone=auto",
                    lat, lon
                )
                val cur = JSONObject(get(url)).getJSONObject("current")
                prefs.edit()
                    .putFloat("temp", cur.getDouble("temperature_2m").toFloat())
                    .putInt("code", cur.getInt("weather_code"))
                    .putLong("time", System.currentTimeMillis())
                    .apply()
                main.post(done)
            } catch (_: Exception) {
            } finally {
                loading = false
            }
        }
    }

    /** Ort suchen (z. B. „Berlin“) und speichern. Ergebnis: gefundener Name oder null. */
    fun setPlace(c: Context, query: String, done: (String?) -> Unit) {
        thread {
            val found = try {
                val url = "https://geocoding-api.open-meteo.com/v1/search?count=1&language=de&format=json&name=" +
                    URLEncoder.encode(query, "UTF-8")
                val res = JSONObject(get(url)).optJSONArray("results")?.optJSONObject(0)
                if (res == null) null else {
                    val name = res.getString("name") + (res.optString("admin1").takeIf { it.isNotBlank() }?.let { ", $it" } ?: "")
                    p(c).edit()
                        .putString("name", name)
                        .putFloat("lat", res.getDouble("latitude").toFloat())
                        .putFloat("lon", res.getDouble("longitude").toFloat())
                        .putLong("time", 0)
                        .apply()
                    name
                }
            } catch (_: Exception) {
                null
            }
            main.post { done(found) }
        }
    }

    private fun get(url: String): String {
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = 8000
        con.readTimeout = 8000
        con.setRequestProperty("User-Agent", "MeinTelefon/1.0")
        return con.inputStream.bufferedReader().use { it.readText() }.also { con.disconnect() }
    }

    /** Vorhersage (aktuell, stündlich, 6 Tage) laden; Ergebnis als JSON, bei Fehler die letzte gespeicherte. */
    fun forecast(c: Context, done: (JSONObject?) -> Unit) {
        val prefs = p(c)
        val saved = prefs.getString("full", null)?.let { try { JSONObject(it) } catch (_: Exception) { null } }
        if (!prefs.contains("lat")) {
            done(null); return
        }
        val lat = prefs.getFloat("lat", 0f)
        val lon = prefs.getFloat("lon", 0f)
        thread {
            val fresh = try {
                val url = String.format(
                    Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.3f&longitude=%.3f" +
                        "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m" +
                        "&hourly=temperature_2m,weather_code,precipitation_probability" +
                        "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                        "&timezone=auto&forecast_days=6",
                    lat, lon
                )
                JSONObject(get(url)).also { j ->
                    val cur = j.getJSONObject("current")
                    prefs.edit().putString("full", j.toString())
                        .putFloat("temp", cur.getDouble("temperature_2m").toFloat())
                        .putInt("code", cur.getInt("weather_code"))
                        .putLong("time", System.currentTimeMillis())
                        .putLong("fullTime", System.currentTimeMillis())
                        .apply()
                }
            } catch (_: Exception) {
                null
            }
            main.post { done(fresh ?: saved) }
        }
    }

    fun fullTime(c: Context) = p(c).getLong("fullTime", 0)

    fun describe(code: Int) = when (code) {
        0 -> "Sonnig"
        1 -> "Überwiegend sonnig"
        2 -> "Teils bewölkt"
        3 -> "Bewölkt"
        45, 48 -> "Nebel"
        in 51..57 -> "Nieselregen"
        in 61..67 -> "Regen"
        in 71..77 -> "Schnee"
        in 80..82 -> "Regenschauer"
        85, 86 -> "Schneeschauer"
        in 95..99 -> "Gewitter"
        else -> ""
    }

    fun symbol(code: Int) = when (code) {
        0 -> "☀️"
        1, 2 -> "🌤️"
        3 -> "☁️"
        45, 48 -> "🌫️"
        in 51..67, in 80..82 -> "🌧️"
        in 71..77, 85, 86 -> "❄️"
        in 95..99 -> "⛈️"
        else -> "🌡️"
    }

    /** Nur die Temperatur, z. B. „-2°“ – für die enge obere Leiste. */
    fun temp(c: Context): String? {
        val n = cached(c) ?: return null
        if (System.currentTimeMillis() - n.time > 6 * 3600_000L) return null
        return "${Math.round(n.temp)}°"
    }

    fun text(c: Context): String? {
        val n = cached(c) ?: return null
        if (System.currentTimeMillis() - n.time > 6 * 3600_000L) return null
        // Temperatur zuerst: sie ist das Wichtigste und darf nie abgeschnitten werden
        return "${Math.round(n.temp)}° ${symbol(n.code)}"
    }
}

/** Empfangsbalken (0–4), hell = vorhanden. */
class SignalView(c: Context) : View(c) {
    private var level = 0
    private val on = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.TEXT }
    private val off = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF4A4A4A.toInt() }

    fun update() {
        level = try {
            context.getSystemService(TelephonyManager::class.java).signalStrength?.level ?: 0
        } catch (_: Exception) {
            0
        }
        contentDescription = "Empfang $level von 4"
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val gap = width * 0.08f
        val bw = (width - gap * 3) / 4
        for (i in 0 until 4) {
            val h = height * (i + 1) / 4f
            val x = i * (bw + gap)
            canvas.drawRoundRect(x, height - h, x + bw, height.toFloat(), bw * 0.2f, bw * 0.2f, if (i < level) on else off)
        }
    }
}
