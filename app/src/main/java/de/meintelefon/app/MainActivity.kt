package de.meintelefon.app

import android.Manifest
import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.provider.MediaStore
import android.provider.Telephony
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.TextClock
import kotlin.math.abs

/**
 * Startbildschirm: Uhr, Datum, Akku, große Bild-Kacheln.
 * Seite 1 ist fest, weitere Seiten (Apps, Kontakte) per Wischen oder Pfeil.
 */
class MainActivity : BaseActivity() {

    private class Spec(
        val icon: Int, val label: String, val color: Int, val alert: Boolean,
        val drawable: Drawable? = null, val action: () -> Unit,
    )

    private var page = 0
    private val anims = mutableListOf<ValueAnimator>()
    private var battery: BatteryView? = null
    private var signal: SignalView? = null
    private var weatherView: android.widget.TextView? = null
    private val ticker = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            signal?.update()
            ticker.postDelayed(this, 20_000)
        }
    }
    private var batteryIntent: Intent? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            batteryIntent = i
            battery?.update(i)
        }
    }
    private val notifListener: () -> Unit = { runOnUiThread { build() } }

    private val gestures by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                val dx = e2.x - (e1?.x ?: e2.x)
                val dy = e2.y - (e1?.y ?: e2.y)
                if (abs(dx) > dp(80) && abs(dx) > abs(dy) * 1.5f && abs(vx) > 500) {
                    go(if (dx < 0) page + 1 else page - 1)
                    return true
                }
                return false
            }
        })
    }

    /** Wischen nach links/rechts wechselt die Seite, ohne dabei eine Kachel auszulösen. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (gestures.onTouchEvent(ev)) {
            val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onResume() {
        super.onResume()
        batteryIntent = registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        NotifState.listener = notifListener
        Lock.start(this)
        rebindListener()
        build()
        val before = Updater.available(this)
        Updater.check(this) { r, _ -> if (r != null && before == null && !isFinishing) build() }
        ticker.postDelayed(tick, 20_000)
    }

    override fun onPause() {
        ticker.removeCallbacks(tick)
        unregisterReceiver(batteryReceiver)
        if (NotifState.listener === notifListener) NotifState.listener = null
        anims.forEach { it.cancel() }
        anims.clear()
        super.onPause()
    }

    /**
     * Nach einem Update (oder wenn MIUI die App beendet hat) verbindet Android den Benachrichtigungs-Dienst
     * oft nicht von selbst neu – dann blinkt nichts mehr. Darum hier anstoßen.
     */
    private fun rebindListener() {
        if (NotifState.connected) return
        val cn = ComponentName(this, NotifListener::class.java)
        val nm = getSystemService(android.app.NotificationManager::class.java)
        if (!nm.isNotificationListenerAccessGranted(cn)) return
        try {
            android.service.notification.NotificationListenerService.requestRebind(cn)
        } catch (_: Exception) {
        }
        // Hilft das nicht (z. B. bei MIUI): Dienst kurz aus- und wieder einschalten, dann verbindet Android ihn neu.
        ticker.postDelayed({
            if (NotifState.connected) return@postDelayed
            try {
                val pm = packageManager
                pm.setComponentEnabledSetting(cn, android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    android.content.pm.PackageManager.DONT_KILL_APP)
                pm.setComponentEnabledSetting(cn, android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    android.content.pm.PackageManager.DONT_KILL_APP)
            } catch (_: Exception) {
            }
        }, 3000)
    }

    /** Home-Taste auf der Startseite: zurück zu Seite 1. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (page != 0) {
            page = 0; build()
        }
    }

    private fun pageCount() = 1 + Store.pages(this).size

    private fun go(p: Int) {
        val np = p.coerceIn(0, pageCount() - 1)
        if (np != page) {
            page = np; build()
        }
    }

    private fun build() {
        anims.forEach { it.cancel() }
        anims.clear()
        if (page >= pageCount()) page = 0
        screen(null, scroll = false)

        add(header())

        if (!Setup.ready(this) && page == 0) {
            add(Ui.button(this, "⚠ Einrichtung nicht fertig", C.WARN, 20f) { open(SettingsActivity::class.java) }.apply {
                minHeight = dp(56)
            })
        }

        Updater.available(this)?.let { r ->
            if (page == 0) add(Ui.button(this, "⬇ Neue Version – hier tippen", C.WARN, 20f) {
                Updater.install(this, r) { msg -> Phone.toast(this, msg) }
            }.apply { minHeight = dp(56) })
        }

        // Kachel-Raster: 3 Reihen à 2 Kacheln, füllt den Bildschirm
        val specs = if (page == 0) mainTiles() else pageTiles(page - 1)
        val grid = Ui.col(this)
        val labels = Store.showLabels(this)
        val filled = Store.filled(this)
        for (row in 0 until 3) {
            val r = Ui.row(this)
            for (col in 0 until 2) {
                val s = specs.getOrNull(row * 2 + col)
                if (s == null) {
                    r.addView(View(this), Ui.lp(0, MATCH, 1f, dp(5)))
                } else {
                    val t = Ui.tile(this, s.icon, s.label, s.color, s.drawable, labels, filled = filled, onClick = s.action)
                    if (s.alert) anims += Ui.blink(t)
                    r.addView(t.view, Ui.lp(0, MATCH, 1f, dp(5)))
                }
            }
            grid.addView(r, Ui.lp(MATCH, 0, 1f))
        }
        body.addView(grid, Ui.lp(MATCH, 0, 1f))

        // Seitenwechsel
        val n = pageCount()
        if (n > 1) {
            val nav = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
            val prev = Ui.tile(this, R.drawable.ic_arrow_left, "", if (page > 0) C.GREY else C.CARD, showLabel = false, filled = filled && page > 0) { go(page - 1) }
            val next = Ui.tile(this, R.drawable.ic_arrow_right, "", if (page < n - 1) C.GREY else C.CARD, showLabel = false, filled = filled && page < n - 1) { go(page + 1) }
            if (page < n - 1 && (page + 1 until n).any { p -> pageHasAlert(p) }) anims += Ui.blink(next)
            if (page > 0 && (0 until page).any { p -> pageHasAlert(p) }) anims += Ui.blink(prev)
            nav.addView(prev.view, Ui.lp(0, dp(70), 1f, dp(5)))
            nav.addView(Ui.text(this, (0 until n).joinToString("  ") { if (it == page) "●" else "○" }, 26f).apply {
                gravity = Gravity.CENTER
            }, Ui.lp(0, WRAP, 1f))
            nav.addView(next.view, Ui.lp(0, dp(70), 1f, dp(5)))
            body.addView(nav, Ui.lp())
        }
    }

    /**
     * Obere Leiste: Akku, Empfang, Wetter / Wochentag, Datum, Uhr.
     * Antippen = Wecker, lange drücken = Einstellungen.
     */
    private fun header(): View {
        val box = Ui.card(this, C.GREY).apply {
            setOnClickListener { openAlarm() }
            setOnLongClickListener { open(SettingsActivity::class.java); true }
            contentDescription = "Wecker öffnen"
        }

        val top = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        battery = BatteryView(this).also {
            it.update(batteryIntent)
            top.addView(it, Ui.lp(dp(128), dp(50)))
        }
        signal = SignalView(this).also {
            it.update()
            top.addView(it, Ui.lp(dp(44), dp(36)).apply { leftMargin = dp(12) })
        }
        // Glocke, wenn irgendein Wecker gestellt ist (auch in einer anderen Wecker-App)
        if (getSystemService(android.app.AlarmManager::class.java).nextAlarmClock != null) {
            top.addView(android.widget.ImageView(this).apply {
                setImageResource(R.drawable.ic_alarm)
                imageTintList = android.content.res.ColorStateList.valueOf(C.YELLOW)
            }, Ui.lp(dp(38), dp(38)).apply { leftMargin = dp(8) })
        }
        weatherView = Ui.text(this, Weather.temp(this) ?: "", 40f, bold = true).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            maxLines = 1
            includeFontPadding = false
            // Schrift wird kleiner, wenn der Platz nicht reicht – statt abgeschnitten zu werden
            setAutoSizeTextTypeUniformWithConfiguration(14, 48, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            // Temperatur antippen = Wetter-App
            setOnClickListener { open(WeatherActivity::class.java) }
        }
        top.addView(weatherView, Ui.lp(0, dp(56), 1f).apply { leftMargin = dp(6) })
        box.addView(top, Ui.lp())

        val bottom = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val dates = Ui.col(this)
        dates.addView(TextClock(this).apply {
            format24Hour = "EEE d."; format12Hour = "EEE d."
            isAllCaps = true
            setTextColor(C.TEXT); size(32f); typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        })
        dates.addView(TextClock(this).apply {
            format24Hour = "MMMM yyyy"; format12Hour = "MMMM yyyy"
            isAllCaps = true
            setTextColor(C.MUTED); size(17f)
            maxLines = 1
        })
        bottom.addView(dates, Ui.lp(0, WRAP, 1f))
        bottom.addView(TextClock(this).apply {
            format24Hour = "HH:mm"; format12Hour = "HH:mm"
            setTextColor(C.TEXT); size(46f); typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
            maxLines = 1
        })
        box.addView(bottom, Ui.lp().apply { topMargin = dp(6) })

        Weather.refresh(this) { weatherView?.text = Weather.temp(this) ?: "" }
        return box
    }

    private fun pageHasAlert(p: Int) = (if (p == 0) mainTiles() else pageTiles(p - 1)).any { it?.alert == true }

    private fun mainTiles(): List<Spec?> = Store.mainTiles(this).map { specFor(it) }

    private fun pageTiles(i: Int): List<Spec?> = (Store.pages(this).getOrNull(i) ?: emptyList()).map { specFor(it) }

    /** Eine Kachel: eingebaute Funktion, App oder Kontakt. */
    private fun specFor(t: PageTile): Spec? {
        if (t.type == "fn") return fnSpec(t.cls)
        if (t.type == "empty") return null
        val own = if (t.type == "app" && t.pkg == packageName) AppsActivity.iconFor(t.cls) else null
        return if (own != null) {
            Spec(own, t.label, if (own == R.drawable.ic_weather) C.BLUE else C.ORANGE, false) {
                startActivity(Intent().setClassName(this, t.cls))
            }
        } else if (t.type == "app") {
            val icon = try {
                packageManager.getActivityIcon(ComponentName(t.pkg, t.cls))
            } catch (_: Exception) {
                null
            }
            Spec(R.drawable.ic_apps, t.label, C.CARD, t.pkg in NotifState.packages, icon) { launch(t) }
        } else {
            Spec(R.drawable.ic_person, t.label, C.TEAL, false) { Phone.call(this, t.number) }
        }
    }

    private fun fnSpec(key: String): Spec? {
        val smsApp = Telephony.Sms.getDefaultSmsPackage(this)
        val label = Store.FUNCTIONS[key] ?: return null
        return when (key) {
            "phone" -> Spec(R.drawable.ic_phone, label, C.GREEN, CallLogs.missed(this) > 0) { open(PhoneHubActivity::class.java) }
            "sms" -> Spec(R.drawable.ic_message, label, C.BLUE,
                unreadSms() > 0 || (smsApp != null && smsApp in NotifState.packages)) { open(MessagesActivity::class.java) }
            "camera" -> Spec(R.drawable.ic_camera, label, C.ORANGE, false) { openCamera() }
            "gallery" -> Spec(R.drawable.ic_gallery, label, C.TEAL, false) { openGallery() }
            "alarm" -> Spec(R.drawable.ic_alarm, label, C.PURPLE, false) { openAlarm() }
            // Apps blinkt, solange eine andere App (z. B. WhatsApp) eine ungelesene Nachricht oben hat
            "apps" -> Spec(R.drawable.ic_apps, label, C.GREY, otherAppAlert(smsApp)) { open(AppsActivity::class.java) }
            "weather" -> Spec(R.drawable.ic_weather, label, C.BLUE, false) { open(WeatherActivity::class.java) }
            "calc" -> Spec(R.drawable.ic_calc, label, C.ORANGE, false) { open(CalcActivity::class.java) }
            "contacts" -> Spec(R.drawable.ic_person, label, C.TEAL, false) { open(ContactsActivity::class.java) }
            "notes" -> Spec(R.drawable.ic_note, label, C.YELLOW, false) { open(NotesActivity::class.java) }
            else -> null
        }
    }

    private fun otherAppAlert(smsApp: String?): Boolean {
        val onPages = (Store.pages(this).flatten() + Store.mainTiles(this)).map { it.pkg }.toSet()
        val dialer = getSystemService(android.telecom.TelecomManager::class.java).defaultDialerPackage
        return NotifState.important.any { it != smsApp && it != dialer && it !in onPages && it != "com.android.server.telecom" }
    }

    /** Wecker öffnen: eigener Wecker oder die in den Einstellungen gewählte App (z. B. BIG Alarm). */
    private fun openAlarm() {
        val app = Store.alarmApp(this)
        if (app.contains("/")) {
            val (pkg, cls) = app.split("/", limit = 2)
            try {
                startActivity(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(ComponentName(pkg, cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return
            } catch (_: Exception) {
                Phone.toast(this, "Wecker-App nicht gefunden – eigener Wecker wird geöffnet.")
            }
        }
        open(AlarmsActivity::class.java)
    }
    private fun launch(t: PageTile) {
        Store.addRecentApp(this, t.pkg, t.cls)
        try {
            startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(ComponentName(t.pkg, t.cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            Phone.toast(this, "Diese App ist nicht mehr installiert.")
        }
    }

    private fun openCamera() {
        try {
            startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        } catch (_: Exception) {
            Phone.toast(this, "Keine Kamera-App gefunden.")
        }
    }

    private fun openGallery() = open(GalleryActivity::class.java)

    @Suppress("unused")
    private fun openSystemGallery() {
        try {
            startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY))
        } catch (_: Exception) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW).setType("image/*"))
            } catch (_: Exception) {
                Phone.toast(this, "Keine Foto-App gefunden.")
            }
        }
    }

    private fun unreadSms(): Int {
        if (!Phone.has(this, Manifest.permission.READ_SMS)) return 0
        var n = 0
        try {
            contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.THREAD_ID, Telephony.Sms.DATE),
                "${Telephony.Sms.DATE} > ?", arrayOf(Store.installTime(this).toString()), null
            )?.use {
                while (it.moveToNext()) if (it.getLong(1) > Store.seen(this, it.getLong(0))) n++
            }
        } catch (_: Exception) {
        }
        return n
    }
}
