package de.meintelefon.app

import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.view.inputmethod.InputMethodManager

/** Einstellungen – nur für den Helfer gedacht (Startseite: Uhr lange drücken). */
class SettingsActivity : BaseActivity() {

    private var requestedRole: String? = null

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun ok(s: String) = add(Ui.text(this, "✓ $s", 22f))

    private fun todo(s: String, action: () -> Unit) = add(Ui.button(this, s, C.WARN, 22f, action))

    private fun build() {
        screen("Einstellungen")
        add(Ui.text(this, "Diese Seite öffnet sich, wenn man auf der Startseite lange auf die Uhr drückt.", 18f, C.MUTED))

        heading("Einrichtung")
        val missing = Setup.missing(this)
        if (missing.isEmpty()) ok("Alle Berechtigungen erteilt")
        else {
            todo("Berechtigungen erteilen (${missing.size} fehlen)") { requestPermissions(missing.toTypedArray(), 1) }
            add(Ui.button(this, "Berechtigungen in Android öffnen", C.GREY, 20f) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            })
        }

        roleButton(RoleManager.ROLE_DIALER, "Telefon-App")
        roleButton(RoleManager.ROLE_HOME, "Startbildschirm")

        val nm = getSystemService(NotificationManager::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent()) {
            todo("Anruf- und Weckerbildschirm erlauben") {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
            }
        }

        val listener = ComponentName(this, NotifListener::class.java)
        if (nm.isNotificationListenerAccessGranted(listener)) ok("Kacheln blinken bei Benachrichtigungen")
        else todo("Blinken bei Benachrichtigungen erlauben") {
            try {
                startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener.flattenToString())
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }

        val pm = getSystemService(PowerManager::class.java)
        if (pm.isIgnoringBatteryOptimizations(packageName)) ok("Akku-Optimierung ist aus (Wecker zuverlässig)")
        else todo("Akku-Optimierung ausschalten (für Wecker)") {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }

        heading("Große Tastatur")
        val imm = getSystemService(InputMethodManager::class.java)
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val current = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: ""
        if (!enabled) todo("1. Tastatur in Android einschalten") { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        else ok("Tastatur ist eingeschaltet")
        if (current.startsWith(packageName)) ok("Große Tastatur wird benutzt")
        else add(Ui.button(this, "2. Große Tastatur auswählen", if (enabled) C.WARN else C.GREY, 22f) { imm.showInputMethodPicker() })
        add(Ui.text(this, "Diktat: oben auf der Tastatur „🎤 Sprechen“ tippen. Mit „Deutsch / Türkçe“ wird die Sprache gewechselt.", 18f, C.MUTED))

        heading("Startseite")
        val pages = Store.pages(this)
        add(Ui.button(this, "Kacheln belegen und Seiten einrichten (${pages.size + 1})", C.TEAL, 22f) { open(PageEditActivity::class.java) })
        val filled = Store.filled(this)
        add(Ui.button(this, if (filled) "Kacheln: farbig gefüllt (starker Kontrast)" else "Kacheln: nur farbiger Rand", if (filled) C.BLUE else C.GREY, 22f) {
            Store.setFilled(this, !filled); build()
        })

        heading("Wecker-App")
        val alarmApp = Store.alarmApp(this)
        val alarmName = if (alarmApp.isEmpty()) "Eigener Wecker" else try {
            val (pkg, cls) = alarmApp.split("/", limit = 2)
            packageManager.getActivityInfo(ComponentName(pkg, cls), 0).loadLabel(packageManager).toString()
        } catch (_: Exception) {
            "Nicht mehr installiert"
        }
        add(Ui.text(this, "Uhr oben und Wecker-Kachel öffnen: $alarmName", 22f))
        add(Ui.button(this, "Andere Wecker-App wählen (z. B. BIG Alarm)", C.BLUE, 20f) {
            startActivityForResult(Intent(this, AppsActivity::class.java).putExtra("pick", true), 5)
        })
        if (alarmApp.isNotEmpty()) add(Ui.button(this, "Wieder eigenen Wecker benutzen", C.GREY, 20f) {
            Store.setAlarmApp(this, ""); build()
        })
        val labels = Store.showLabels(this)
        add(Ui.button(this, if (labels) "Text unter den Bildern: AN" else "Text unter den Bildern: AUS", if (labels) C.BLUE else C.GREY, 22f) {
            Store.setShowLabels(this, !labels); build()
        })

        heading("Eigener Sperrbildschirm")
        val lockOn = Lock.enabled(this)
        add(Ui.button(this, if (lockOn) "Eigener Sperrbildschirm: AN" else "Eigener Sperrbildschirm: AUS", if (lockOn) C.BLUE else C.GREY, 22f) {
            Lock.setEnabled(this, !lockOn); build()
        })
        if (lockOn) {
            if (Lock.canShow(this)) ok("Darf sich vor andere Apps legen")
            else todo("„Über anderen Apps anzeigen“ erlauben") {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            if (android.os.Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)) {
                add(Ui.button(this, "Xiaomi: „Pop-up-Fenster im Hintergrund“ und „Auf Sperrbildschirm anzeigen“ erlauben", C.WARN, 20f) {
                    try {
                        startActivity(
                            Intent("miui.intent.action.APP_PERM_EDITOR")
                                .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
                                .putExtra("extra_pkgname", packageName)
                        )
                    } catch (_: Exception) {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                    }
                })
            }
            add(Ui.text(this, "Beim Ausschalten des Bildschirms legt sich unser Sperrbildschirm vor den von Xiaomi. " +
                "Ist am Handy eine PIN eingestellt, wird sie nach dem Öffnen trotzdem abgefragt.", 18f, C.MUTED))
        }

        heading("Wetter oben auf der Startseite")
        val place = Weather.place(this)
        add(Ui.text(this, if (place.isEmpty()) "Noch kein Ort eingestellt." else "Ort: $place", 22f))
        val placeInput = Ui.input(this, "Ort, z. B. Berlin")
        add(placeInput)
        add(Ui.button(this, "Ort speichern", C.BLUE, 22f) {
            val q = placeInput.text.toString().trim()
            if (q.isEmpty()) return@button
            Phone.toast(this, "Suche …")
            Weather.setPlace(this, q) { found ->
                Phone.toast(this, if (found != null) "Gefunden: $found" else "Ort nicht gefunden (Internet?)")
                build()
            }
        })

        heading("Schriftgröße")
        val r = Ui.row(this)
        listOf("Normal" to 1.1f, "Groß" to 1.3f, "Sehr groß" to 1.5f).forEach { (label, f) ->
            val active = Store.textScale(this) == f
            r.addView(Ui.button(this, label, if (active) C.BLUE else C.GREY, 18f) {
                Store.setTextScale(this, f); build()
            }, Ui.lp(0, WRAP, 1f, dp(4)))
        }
        body.addView(r, Ui.lp())

        heading("Ausprobieren")
        add(Ui.iconButton(this, R.drawable.ic_phone, "Test-Anruf anzeigen", C.GREEN, 24f) {
            startActivity(Intent(this, InCallActivity::class.java).putExtra("demo", true))
        })

        heading("Updates")
        val ver = packageManager.getPackageInfo(packageName, 0)
        add(Ui.text(this, "Installiert: Version ${ver.versionName} (${ver.longVersionCode})", 20f, C.MUTED))
        val status = Ui.text(this, "", 20f, C.YELLOW)
        add(Ui.button(this, "Nach Updates suchen", C.BLUE, 22f) {
            status.text = "Suche …"
            Updater.check(this, force = true) { r, err ->
                when {
                    r != null -> {
                        status.text = "Neue Version ${r.code} gefunden."
                        Updater.install(this, r) { msg -> status.text = msg }
                    }
                    err != null -> status.text = err
                    else -> status.text = "Die App ist aktuell."
                }
            }
        })
        add(status)

        heading("Sonstiges")
        add(Ui.button(this, "Android-Einstellungen öffnen", C.GREY, 22f) { startActivity(Intent(Settings.ACTION_SETTINGS)) })
        add(Ui.text(this, "Mein Telefon ${ver.versionName}", 18f, C.MUTED))
    }

    private fun roleButton(role: String, label: String) {
        if (Setup.hasRole(this, role)) ok("Ist die $label")
        else todo("Als $label festlegen") { askRole(role) }
    }

    private fun askRole(role: String) {
        requestedRole = role
        val rm = getSystemService(RoleManager::class.java)
        try {
            if (rm.isRoleAvailable(role)) {
                startActivityForResult(rm.createRequestRoleIntent(role), 2)
                return
            }
        } catch (_: Exception) {
        }
        fallback(role)
    }

    private fun fallback(role: String) {
        val i = if (role == RoleManager.ROLE_HOME) Intent(Settings.ACTION_HOME_SETTINGS)
        else Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
        try {
            startActivity(i)
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 5) {
            if (resultCode == RESULT_OK && data != null) {
                val pkg = data.getStringExtra("pkg") ?: return
                val cls = data.getStringExtra("cls") ?: return
                Store.setAlarmApp(this, if (pkg == packageName) "" else "$pkg/$cls")
            }
            return
        }
        val role = requestedRole ?: return
        if (requestCode == 2 && !Setup.hasRole(this, role)) fallback(role)
    }
}
