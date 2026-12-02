package de.meintelefon.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Updates über GitHub-Releases („OTA“): Die App fragt die neueste Version ab,
 * lädt die APK herunter und öffnet den Android-Installationsdialog.
 * Ein Release muss den Tag „v<versionCode>“ haben (z. B. v3) und eine .apk-Datei enthalten.
 */
object Updater {
    const val REPO = "Tv3223/mein-telefon"

    data class Release(val code: Long, val name: String, val apkUrl: String)

    private val main = Handler(Looper.getMainLooper())
    private fun p(c: Context) = c.getSharedPreferences("update", Context.MODE_PRIVATE)

    fun currentCode(c: Context): Long = c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode

    /** Zuletzt gefundenes Update (oder null). */
    fun available(c: Context): Release? {
        val code = p(c).getLong("code", 0)
        if (code <= currentCode(c)) return null
        return Release(code, p(c).getString("name", "") ?: "", p(c).getString("url", "") ?: "")
    }

    /** Höchstens einmal pro Tag automatisch prüfen; [force] = sofort. */
    fun check(c: Context, force: Boolean = false, done: (Release?, String?) -> Unit) {
        val last = p(c).getLong("checked", 0)
        if (!force && System.currentTimeMillis() - last < 24 * 3600_000L) {
            done(available(c), null); return
        }
        thread {
            var error: String? = null
            try {
                val con = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
                con.connectTimeout = 8000; con.readTimeout = 8000
                con.setRequestProperty("Accept", "application/vnd.github+json")
                con.setRequestProperty("User-Agent", "MeinTelefon")
                if (con.responseCode == 200) {
                    val j = JSONObject(con.inputStream.bufferedReader().use { it.readText() })
                    val code = j.getString("tag_name").trimStart('v', 'V').toLongOrNull() ?: 0
                    val assets = j.getJSONArray("assets")
                    var url = ""
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        if (a.getString("name").endsWith(".apk")) url = a.getString("browser_download_url")
                    }
                    p(c).edit().putLong("code", code).putString("name", j.optString("name"))
                        .putString("url", url).putLong("checked", System.currentTimeMillis()).apply()
                } else error = "Keine Version gefunden (${con.responseCode})"
                con.disconnect()
            } catch (e: Exception) {
                error = "Keine Internetverbindung"
            }
            main.post { done(available(c), error) }
        }
    }

    /** APK herunterladen und Installation starten (Android fragt einmal „Installieren?“). */
    fun install(c: Context, r: Release, progress: (String) -> Unit) {
        if (!c.packageManager.canRequestPackageInstalls()) {
            progress("Bitte „Unbekannte Apps installieren“ für Mein Telefon erlauben.")
            c.startActivity(
                Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:${c.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        progress("Wird heruntergeladen …")
        thread {
            try {
                val file = File(c.cacheDir, "update.apk")
                val con = URL(r.apkUrl).openConnection() as HttpURLConnection
                con.instanceFollowRedirects = true
                con.setRequestProperty("User-Agent", "MeinTelefon")
                con.inputStream.use { input -> file.outputStream().use { input.copyTo(it) } }
                con.disconnect()

                val installer = c.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                val id = installer.createSession(params)
                installer.openSession(id).use { s ->
                    s.openWrite("app", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; s.fsync(out) }
                    val pi = PendingIntent.getBroadcast(
                        c, 7, Intent(c, UpdateReceiver::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    )
                    s.commit(pi.intentSender)
                }
                main.post { progress("Bitte im nächsten Fenster „Installieren“ tippen.") }
            } catch (e: Exception) {
                main.post { progress("Update hat nicht geklappt. Bitte später nochmal.") }
            }
        }
    }
}

/** Android meldet hier den Stand der Installation; bei Bedarf den Bestätigungsdialog öffnen. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                c.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> Phone.toast(c, "Update wurde nicht installiert.")
        }
    }
}
