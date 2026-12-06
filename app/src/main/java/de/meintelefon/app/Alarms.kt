package de.meintelefon.app

import android.app.Activity
import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextClock
import java.util.Calendar

/** Wecker planen. */
object Alarms {
    const val SNOOZE_ID = 100000

    fun fmt(a: Alarm) = String.format("%02d:%02d", a.hour, a.minute)

    fun put(c: Context, a: Alarm) {
        Store.saveAlarms(c, Store.alarms(c).filter { it.id != a.id } + a)
        schedule(c, a)
    }

    fun delete(c: Context, id: Int) {
        Store.saveAlarms(c, Store.alarms(c).filter { it.id != id })
        cancel(c, id)
    }

    fun next(a: Alarm): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, a.hour); set(Calendar.MINUTE, a.minute)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= System.currentTimeMillis() + 1000) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    /** „heute“ oder „morgen“ – für die Anzeige. */
    fun whenText(a: Alarm): String {
        val t = Calendar.getInstance().apply { timeInMillis = next(a) }
        val today = Calendar.getInstance()
        return if (t.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)) "heute" else "morgen"
    }

    private fun pi(c: Context, id: Int) = PendingIntent.getBroadcast(
        c, id, Intent(c, AlarmReceiver::class.java).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun schedule(c: Context, a: Alarm) = if (a.enabled) at(c, a.id, next(a)) else cancel(c, a.id)

    fun at(c: Context, id: Int, time: Long) {
        val am = c.getSystemService(AlarmManager::class.java)
        val show = PendingIntent.getActivity(c, 0, Intent(c, AlarmsActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(time, show), pi(c, id))
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi(c, id))
        }
    }

    fun cancel(c: Context, id: Int) = c.getSystemService(AlarmManager::class.java).cancel(pi(c, id))

    fun rescheduleAll(c: Context) = Store.alarms(c).forEach { schedule(c, it) }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getIntExtra("id", -1)
        Store.alarms(c).firstOrNull { it.id == id }?.let { a ->
            if (a.daily) Alarms.schedule(c, a) else Alarms.put(c, a.copy(enabled = false))
        }
        c.startForegroundService(Intent(c, AlarmService::class.java))
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Alarms.rescheduleAll(c)
        Lock.start(c)
    }
}

object AlarmState {
    var ringing = false
    var listener: (() -> Unit)? = null
}

/** Spielt den Weckton laut ab, bis „AUS“ gedrückt wird (höchstens 10 Minuten). */
class AlarmService : Service() {
    private var player: MediaPlayer? = null
    private var vib: Vibrator? = null
    private val h = Handler(Looper.getMainLooper())

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        when (i?.action) {
            "stop" -> stopAll()
            "snooze" -> {
                Alarms.at(this, Alarms.SNOOZE_ID, System.currentTimeMillis() + 5 * 60_000L)
                stopAll()
            }
            else -> ring()
        }
        return START_NOT_STICKY
    }

    private fun action(a: String, code: Int) = PendingIntent.getService(
        this, code, Intent(this, AlarmService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE
    )

    private fun ring() {
        val full = PendingIntent.getActivity(
            this, 1, Intent(this, AlarmRingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, Notifs.CH_ALARM)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Wecker")
            .setContentText("Zum Ausschalten tippen")
            .setCategory(Notification.CATEGORY_ALARM)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "AUS", action("stop", 2)).build())
            .addAction(Notification.Action.Builder(null, "5 Min. später", action("snooze", 3)).build())
            .build()
        startForeground(Notifs.ID_ALARM, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)

        if (player == null) {
            val uri = Store.alarmSound(this)?.let { android.net.Uri.parse(it) }
                ?: RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            player = try {
                MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                    )
                    setDataSource(this@AlarmService, uri)
                    isLooping = true
                    prepare()
                    start()
                }
            } catch (_: Exception) {
                null
            }
        }
        if (vib == null) {
            vib = Compat.vibrator(this).apply {
                vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0))
            }
        }
        AlarmState.ringing = true
        try {
            startActivity(Intent(this, AlarmRingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
        h.removeCallbacksAndMessages(null)
        h.postDelayed({ stopAll() }, 10 * 60_000L)
    }

    private fun stopAll() {
        h.removeCallbacksAndMessages(null)
        player?.let {
            try { it.stop() } catch (_: Exception) {}
            it.release()
        }
        player = null
        vib?.cancel(); vib = null
        AlarmState.ringing = false
        AlarmState.listener?.invoke()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        player?.release(); player = null
        vib?.cancel()
        super.onDestroy()
    }
}

/** Vollbild beim Klingeln: Uhrzeit riesig, darunter ein großer roter AUS-Knopf. */
class AlarmRingActivity : Activity() {
    private val close: () -> Unit = { finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = Ui.col(this).apply { setBackgroundColor(C.BG) }
        Ui.applyInsets(root)
        val inner = Ui.col(this).apply { val p = dp(16); setPadding(p, p, p, p) }
        inner.addView(Ui.text(this, "WECKER", 30f, C.YELLOW, bold = true).apply { gravity = Gravity.CENTER }, Ui.lp())
        inner.addView(TextClock(this).apply {
            format24Hour = "HH:mm"; format12Hour = "HH:mm"
            setTextColor(C.TEXT); size(96f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        }, Ui.lp())
        inner.addView(View(this), Ui.lp(MATCH, 0, 1f))
        inner.addView(Ui.tile(this, R.drawable.ic_alarm, "AUS", C.RED, labelSp = 40f, filled = true) { send("stop") }.view,
            Ui.lp(MATCH, dp(260), 0f, dp(8)))
        inner.addView(Ui.button(this, "In 5 Minuten nochmal", C.GREY, 28f) { send("snooze") }, Ui.lp(MATCH, dp(110), 0f, dp(8)))
        root.addView(inner, Ui.lp(MATCH, MATCH))
        setContentView(root)
        AlarmState.listener = close
    }

    private fun send(a: String) {
        startService(Intent(this, AlarmService::class.java).setAction(a))
        finish()
    }

    override fun onDestroy() {
        if (AlarmState.listener === close) AlarmState.listener = null
        super.onDestroy()
    }
}
