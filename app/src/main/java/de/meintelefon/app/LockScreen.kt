package de.meintelefon.app

import android.Manifest
import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.app.Notification
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.provider.Telephony
import android.view.Gravity
import android.view.View
import android.widget.TextClock
import android.window.OnBackInvokedDispatcher

/** Ungelesene SMS (seit Installation, pro Unterhaltung nach „zuletzt angesehen“). */
object Sms {
    fun unread(c: Context): Int {
        if (!Phone.has(c, Manifest.permission.READ_SMS)) return 0
        var n = 0
        try {
            c.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.THREAD_ID, Telephony.Sms.DATE),
                "${Telephony.Sms.DATE} > ?", arrayOf(Store.installTime(c).toString()), null
            )?.use {
                while (it.moveToNext()) if (it.getLong(1) > Store.seen(c, it.getLong(0))) n++
            }
        } catch (_: Exception) {
        }
        return n
    }
}

object Lock {
    fun enabled(c: Context) = c.getSharedPreferences("einstellungen", 0).getBoolean("ownLock", false)
    fun setEnabled(c: Context, b: Boolean) {
        c.getSharedPreferences("einstellungen", 0).edit().putBoolean("ownLock", b).apply()
        if (b) start(c) else c.stopService(Intent(c, LockService::class.java))
    }

    /** Ohne „Über anderen Apps anzeigen“ darf Android unseren Sperrbildschirm nicht öffnen. */
    fun canShow(c: Context) = Settings.canDrawOverlays(c)

    fun start(c: Context) {
        if (!enabled(c)) return
        try {
            c.startForegroundService(Intent(c, LockService::class.java))
        } catch (_: Exception) {
        }
    }
}

/** Läuft unauffällig im Hintergrund und legt beim Ausschalten des Bildschirms unseren Sperrbildschirm davor. */
class LockService : Service() {
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF) showLock()
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val n = Notification.Builder(this, Notifs.CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Mein Telefon")
            .setContentText("Sperrbildschirm aktiv")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(Notifs.ID_SERVICE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(Notifs.ID_SERVICE, n)
        registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Lock.enabled(this)) stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun showLock() {
        if (!Lock.enabled(this) || !Lock.canShow(this)) return
        // Nicht während eines Telefonats (Bildschirm geht am Ohr aus) und nicht, wenn der Wecker klingelt
        val mode = getSystemService(AudioManager::class.java).mode
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_RINGTONE) return
        if (AlarmState.ringing) return
        try {
            startActivity(
                Intent(this, LockActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            )
        } catch (_: Exception) {
        }
    }
}

/** Unser Sperrbildschirm: Uhr, Datum, Akku, Hinweise – Öffnen durch Gedrückthalten. */
class LockActivity : BaseActivity() {
    private val anims = mutableListOf<ValueAnimator>()
    private var battery: BatteryView? = null
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { battery?.update(i) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { }
        }
    }

    @Deprecated("Android < 13")
    @Suppress("DEPRECATION")
    override fun onBackPressed() { /* Zurück macht hier nichts */ }

    override fun onResume() {
        super.onResume()
        val sticky = registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        build(sticky)
    }

    override fun onPause() {
        unregisterReceiver(batteryReceiver)
        anims.forEach { it.cancel() }; anims.clear()
        super.onPause()
    }

    private fun build(batteryIntent: Intent?) {
        anims.forEach { it.cancel() }; anims.clear()
        screen(null, scroll = false)

        val top = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        battery = BatteryView(this).also { it.update(batteryIntent); top.addView(it, Ui.lp(dp(150), dp(50))) }
        top.addView(View(this), Ui.lp(0, 1, 1f))
        top.addView(Ui.text(this, Weather.text(this) ?: "", 28f, bold = true), Ui.lp(WRAP, WRAP))
        add(top)

        add(TextClock(this).apply {
            format24Hour = "HH:mm"; format12Hour = "HH:mm"
            setTextColor(C.TEXT); size(84f); typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER; includeFontPadding = false
        })
        add(TextClock(this).apply {
            format24Hour = "EEEE, d. MMMM"; format12Hour = "EEEE, d. MMMM"
            setTextColor(C.MUTED); size(26f); gravity = Gravity.CENTER
        })

        // Hinweise, rot blinkend
        val missed = CallLogs.missed(this)
        val sms = Sms.unread(this)
        val apps = NotifState.important.mapNotNull { pkg ->
            if (pkg == Telephony.Sms.getDefaultSmsPackage(this) || pkg == "com.android.server.telecom") null
            else try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { null }
        }.distinct()
        val lines = buildList {
            if (missed > 0) add(R.drawable.ic_phone to if (missed == 1) "1 verpasster Anruf" else "$missed verpasste Anrufe")
            if (sms > 0) add(R.drawable.ic_message to if (sms == 1) "1 neue Nachricht" else "$sms neue Nachrichten")
            apps.forEach { add(R.drawable.ic_message to "$it: neue Nachricht") }
        }
        val list = Ui.col(this)
        lines.take(4).forEach { (icon, text) ->
            val t = Ui.tile(this, icon, "", C.RED, showLabel = false) {}
            val row = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(t.view, Ui.lp(dp(70), dp(70), 0f, dp(4)))
            row.addView(Ui.text(this, text, 26f, bold = true).apply { setPadding(dp(12), 0, 0, 0) }, Ui.lp(0, WRAP, 1f))
            anims += Ui.blink(t)
            list.addView(row, Ui.lp())
        }
        body.addView(list, Ui.lp(MATCH, 0, 1f).apply { topMargin = dp(16) })

        // Öffnen: gedrückt halten (verhindert versehentliches Öffnen in der Tasche)
        val open = Ui.tile(this, R.drawable.ic_lock_open, "Zum Öffnen gedrückt halten", C.GREEN, labelSp = 26f, filled = true) {
            Phone.toast(this, "Bitte etwas länger gedrückt halten.")
        }
        open.view.setOnLongClickListener { unlock(); true }
        add(open.view, dp(170))
    }

    private fun unlock() {
        val km = getSystemService(KeyguardManager::class.java)
        val goHome = {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
        }
        if (km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = goHome()
            })
        } else goHome()
    }
}
