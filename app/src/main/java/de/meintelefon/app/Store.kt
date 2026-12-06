package de.meintelefon.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Alarm(val id: Int, val hour: Int, val minute: Int, val enabled: Boolean, val daily: Boolean)

/** Kachel auf Seite 2, 3, …: eine App oder ein Kontakt. */
data class PageTile(
    val type: String, val label: String,
    val pkg: String = "", val cls: String = "", val number: String = "",
)

/** Alle Einstellungen der App, gespeichert auf dem Handy. */
object Store {
    const val MAX_PAGES = 3
    const val MAX_TILES = 6

    private var scaleCache: Float? = null
    private fun p(c: Context) = c.getSharedPreferences("einstellungen", Context.MODE_PRIVATE)

    fun textScale(c: Context): Float =
        scaleCache ?: p(c).getFloat("scale2", 1.3f).also { scaleCache = it }

    fun setTextScale(c: Context, f: Float) {
        scaleCache = f
        p(c).edit().putFloat("scale2", f).apply()
    }

    fun showLabels(c: Context) = p(c).getBoolean("labels", true)
    fun setShowLabels(c: Context, b: Boolean) = p(c).edit().putBoolean("labels", b).apply()

    /** Sprache der Tastatur und des Diktats: "de" oder "tr". */
    fun lang(c: Context) = p(c).getString("lang", "de") ?: "de"
    fun setLang(c: Context, l: String) = p(c).edit().putString("lang", l).apply()

    /** Diktat: Sprache automatisch erkennen (Deutsch oder Türkisch). */
    fun autoLang(c: Context) = p(c).getBoolean("autoLang", false)
    fun setAutoLang(c: Context, on: Boolean) = p(c).edit().putBoolean("autoLang", on).apply()

    /** Zeitpunkt der Installation: ältere SMS gelten nicht als „neu“. */
    fun installTime(c: Context): Long {
        val t = p(c).getLong("install", 0)
        if (t != 0L) return t
        val now = System.currentTimeMillis()
        p(c).edit().putLong("install", now).apply()
        return now
    }

    fun seen(c: Context, thread: Long): Long = maxOf(p(c).getLong("seen_$thread", 0), installTime(c))
    fun setSeen(c: Context, thread: Long, t: Long) = p(c).edit().putLong("seen_$thread", t).apply()

    // ---------- Aussehen ----------

    /** Kacheln farbig gefüllt (mehr Kontrast) oder nur mit farbigem Rand. */
    fun filled(c: Context) = p(c).getBoolean("filled", true)
    fun setFilled(c: Context, b: Boolean) = p(c).edit().putBoolean("filled", b).apply()

    /** Welche Wecker-App sich öffnet ("" = eigener Wecker, sonst "paket/klasse"). */
    fun alarmApp(c: Context) = p(c).getString("alarmApp", "") ?: ""
    fun setAlarmApp(c: Context, v: String) = p(c).edit().putString("alarmApp", v).apply()

    // ---------- Zuletzt benutzte Apps ----------

    /** Neueste zuerst, als "paket/klasse". */
    fun recentApps(c: Context): List<String> =
        (p(c).getString("recent", "") ?: "").split("\n").filter { it.contains("/") }

    fun addRecentApp(c: Context, pkg: String, cls: String) {
        val l = listOf("$pkg/$cls") + recentApps(c).filter { it != "$pkg/$cls" }
        p(c).edit().putString("recent", l.take(4).joinToString("\n")).apply()
    }

    // ---------- Startseite (Seite 1) ----------

    /** Eingebaute Funktionen, die auf eine Kachel gelegt werden können: Schlüssel → Name. */
    val FUNCTIONS = linkedMapOf(
        "phone" to "Telefon", "sms" to "Nachrichten", "camera" to "Kamera", "gallery" to "Fotos",
        "alarm" to "Wecker", "apps" to "Apps", "weather" to "Wetter", "calc" to "Rechner", "contacts" to "Kontakte", "notes" to "Notizen",
    )
    private val DEFAULT_MAIN = listOf("phone", "sms", "camera", "gallery", "alarm", "apps")

    fun mainTiles(c: Context): MutableList<PageTile> {
        val s = p(c).getString("main", null)
            ?: return DEFAULT_MAIN.map { PageTile("fn", FUNCTIONS[it]!!, cls = it) }.toMutableList()
        val arr = JSONArray(s)
        return MutableList(arr.length()) { tileFrom(arr.getJSONObject(it)) }
    }

    fun saveMainTiles(c: Context, l: List<PageTile>) {
        val arr = JSONArray(); l.forEach { arr.put(tileJson(it)) }
        p(c).edit().putString("main", arr.toString()).apply()
    }

    fun resetMainTiles(c: Context) = p(c).edit().remove("main").apply()

    private fun tileFrom(o: JSONObject) =
        PageTile(o.getString("t"), o.optString("l"), o.optString("p"), o.optString("c"), o.optString("n"))

    private fun tileJson(it: PageTile) =
        JSONObject().put("t", it.type).put("l", it.label).put("p", it.pkg).put("c", it.cls).put("n", it.number)

    // ---------- Seiten ----------

    fun pages(c: Context): MutableList<MutableList<PageTile>> {
        val arr = JSONArray(p(c).getString("pages", "[]"))
        return MutableList(arr.length()) { i ->
            val page = arr.getJSONArray(i)
            MutableList(page.length()) { j ->
                val o = page.getJSONObject(j)
                PageTile(
                    o.getString("t"), o.optString("l"), o.optString("p"), o.optString("c"), o.optString("n")
                )
            }
        }
    }

    fun savePages(c: Context, pages: List<List<PageTile>>) {
        val arr = JSONArray()
        pages.forEach { page ->
            val pa = JSONArray()
            page.forEach {
                pa.put(
                    JSONObject().put("t", it.type).put("l", it.label).put("p", it.pkg)
                        .put("c", it.cls).put("n", it.number)
                )
            }
            arr.put(pa)
        }
        p(c).edit().putString("pages", arr.toString()).apply()
    }

    // ---------- Wecker ----------

    fun alarms(c: Context): MutableList<Alarm> {
        val arr = JSONArray(p(c).getString("alarms", "[]"))
        return MutableList(arr.length()) {
            val o = arr.getJSONObject(it)
            Alarm(o.getInt("id"), o.getInt("h"), o.getInt("m"), o.getBoolean("on"), o.getBoolean("daily"))
        }
    }

    fun saveAlarms(c: Context, l: List<Alarm>) {
        val arr = JSONArray()
        l.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("h", it.hour).put("m", it.minute)
                    .put("on", it.enabled).put("daily", it.daily)
            )
        }
        p(c).edit().putString("alarms", arr.toString()).apply()
    }

    /** Eigener Weckton (null = Standard-Weckton des Handys). */
    fun alarmSound(c: Context): String? = p(c).getString("alarmSound", null)
    fun setAlarmSound(c: Context, uri: String?) = p(c).edit().putString("alarmSound", uri).apply()

    fun newAlarmId(c: Context): Int = (alarms(c).maxOfOrNull { it.id } ?: 0) + 1
}
