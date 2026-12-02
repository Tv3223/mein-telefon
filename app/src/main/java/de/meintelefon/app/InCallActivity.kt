package de.meintelefon.app

import android.app.Activity
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.telecom.Call
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/** Anrufbildschirm: riesige Knöpfe für Annehmen, Ablehnen, Auflegen. */
class InCallActivity : Activity() {

    private lateinit var name: TextView
    private lateinit var number: TextView
    private lateinit var status: TextView
    private lateinit var buttons: LinearLayout
    private val h = Handler(Looper.getMainLooper())
    private var layoutKey = ""
    private var prox: PowerManager.WakeLock? = null
    private val listener: () -> Unit = { render() }
    private val tick = object : Runnable {
        override fun run() {
            render(); h.postDelayed(this, 1000)
        }
    }
    private val closer = Runnable { finishAndRemoveTask() }
    private var closing = false

    // ---------- Test-Anruf (nur zum Ansehen, ohne echte Verbindung) ----------
    private val demo get() = intent?.getBooleanExtra("demo", false) == true
    private var demoState = Call.STATE_RINGING
    private var demoStart = 0L
    private var demoSpeaker = false
    private var demoRing: android.media.Ringtone? = null

    private fun speakerOn() = if (demo) demoSpeaker else CallManager.isSpeaker()
    private fun doAnswer() { if (demo) { stopDemoRing(); demoState = Call.STATE_ACTIVE; demoStart = System.currentTimeMillis(); render() } else CallManager.answer() }
    private fun doReject() { if (demo) { stopDemoRing(); demoState = Call.STATE_DISCONNECTED; render() } else CallManager.reject() }
    private fun doHangup() { if (demo) { demoState = Call.STATE_DISCONNECTED; render() } else CallManager.hangup() }
    private fun doSpeaker() { if (demo) { demoSpeaker = !demoSpeaker; layoutKey = ""; render() } else CallManager.toggleSpeaker() }
    private fun stopDemoRing() { demoRing?.stop(); demoRing = null }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = Ui.col(this).apply {
            setBackgroundColor(C.BG)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        Ui.applyInsets(root)
        val inner = Ui.col(this).apply {
            val p = dp(16); setPadding(p, p, p, p)
        }
        name = Ui.text(this, "", 40f, bold = true).apply { gravity = Gravity.CENTER }
        number = Ui.text(this, "", 24f, C.MUTED).apply { gravity = Gravity.CENTER }
        status = Ui.text(this, "", 28f, C.YELLOW).apply { gravity = Gravity.CENTER }
        inner.addView(name, Ui.lp(MATCH, WRAP, 0f, dp(8)))
        inner.addView(number, Ui.lp())
        inner.addView(status, Ui.lp(MATCH, WRAP, 0f, dp(12)))
        inner.addView(View(this), Ui.lp(MATCH, 0, 1f))
        buttons = Ui.col(this)
        inner.addView(buttons, Ui.lp())
        root.addView(inner, Ui.lp(MATCH, MATCH))
        setContentView(root)

        if (demo) {
            val uri = android.media.RingtoneManager.getActualDefaultRingtoneUri(this, android.media.RingtoneManager.TYPE_RINGTONE)
            demoRing = uri?.let { android.media.RingtoneManager.getRingtone(this, it) }?.apply { isLooping = true; play() }
        }

        val pm = getSystemService(PowerManager::class.java)
        if (pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            prox = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "meintelefon:naehe")
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        demoState = Call.STATE_RINGING
        h.removeCallbacks(closer)
        closing = false
        layoutKey = ""
        render()
    }

    override fun onStart() {
        super.onStart()
        CallManager.listeners += listener
        h.post(tick)
    }

    override fun onStop() {
        CallManager.listeners -= listener
        h.removeCallbacks(tick)
        super.onStop()
    }

    override fun onDestroy() {
        stopDemoRing()
        setProx(false)
        h.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun render() {
        if (demo) {
            name.text = "Test-Anruf"
            number.text = "0170 1234567"
            status.text = when (demoState) {
                Call.STATE_RINGING -> "Ruft an …"
                Call.STATE_ACTIVE -> "Verbunden  " + ((System.currentTimeMillis() - demoStart) / 1000).let { String.format("%d:%02d", it / 60, it % 60) }
                else -> "Anruf beendet"
            }
            val key = "demo-$demoState-$demoSpeaker"
            if (key != layoutKey) { layoutKey = key; buildButtons(null, demoState) }
            if (demoState == Call.STATE_DISCONNECTED && !closing) { closing = true; h.postDelayed(closer, 1500) }
            return
        }
        val call = CallManager.current
        val st = (call?.let { Compat.state(it) } ?: Call.STATE_DISCONNECTED)
        if (call != null) {
            val num = CallManager.number(call)
            val n = Phone.display(this, num)
            name.text = n
            number.text = if (n == num) "" else num
        }
        status.text = when (st) {
            Call.STATE_RINGING -> "Ruft an …"
            Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_NEW -> "Wählt …"
            Call.STATE_SELECT_PHONE_ACCOUNT -> "Welche SIM-Karte?"
            Call.STATE_ACTIVE -> "Verbunden  " + duration(call!!)
            Call.STATE_HOLDING -> "Gehalten"
            else -> "Anruf beendet"
        }

        val key = "$st-${CallManager.isSpeaker()}"
        if (key != layoutKey) {
            layoutKey = key
            buildButtons(call, st)
        }
        val talking = st == Call.STATE_ACTIVE || st == Call.STATE_DIALING || st == Call.STATE_CONNECTING
        setProx(talking && !CallManager.isSpeaker())

        if (st == Call.STATE_DISCONNECTED || st == Call.STATE_DISCONNECTING) {
            if (!closing) {
                closing = true
                h.postDelayed(closer, 1500)
            }
        }
    }

    private fun buildButtons(call: Call?, st: Int) {
        buttons.removeAllViews()
        when (st) {
            Call.STATE_RINGING -> {
                val r = Ui.row(this)
                r.addView(Ui.tile(this, R.drawable.ic_phone, "Annehmen", C.GREEN, labelSp = 26f, filled = true) {
                    doAnswer()
                }.view, Ui.lp(0, dp(200), 1f, dp(8)))
                r.addView(Ui.tile(this, R.drawable.ic_call_end, "Ablehnen", C.RED, labelSp = 26f, filled = true) {
                    doReject()
                }.view, Ui.lp(0, dp(200), 1f, dp(8)))
                buttons.addView(r, Ui.lp())
            }
            Call.STATE_SELECT_PHONE_ACCOUNT -> {
                val tm = getSystemService(TelecomManager::class.java)
                val extras = call?.details?.intentExtras
                @Suppress("DEPRECATION")
                val accounts = if (android.os.Build.VERSION.SDK_INT >= 33)
                    extras?.getParcelableArrayList(Call.AVAILABLE_PHONE_ACCOUNTS, PhoneAccountHandle::class.java)
                else extras?.getParcelableArrayList<PhoneAccountHandle>(Call.AVAILABLE_PHONE_ACCOUNTS)
                accounts?.forEachIndexed { i, acc ->
                    val label = try { tm.getPhoneAccount(acc)?.label?.toString() } catch (_: Exception) { null } ?: "SIM ${i + 1}"
                    buttons.addView(Ui.button(this, label, C.BLUE, 28f) { call?.phoneAccountSelected(acc, false) }, Ui.lp(MATCH, dp(110), 0f, dp(8)))
                }
                buttons.addView(Ui.button(this, "ABBRECHEN", C.RED, 28f) { CallManager.hangup() }, Ui.lp(MATCH, dp(110), 0f, dp(8)))
            }
            Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING -> {}
            else -> {
                // Drei gleich große Knöpfe: Lautsprecher, Leiser, Lauter
                val r = Ui.row(this)
                val speaker = speakerOn()
                r.addView(Ui.tile(this, R.drawable.ic_speaker, if (speaker) "AN" else "AUS", if (speaker) C.BLUE else C.GREY, labelSp = 24f) {
                    doSpeaker()
                    // Anzeige sofort umschalten, Android bestätigt kurz danach
                    h.postDelayed({ layoutKey = ""; render() }, 400)
                }.view, Ui.lp(0, dp(130), 1f, dp(6)))
                r.addView(Ui.tile(this, R.drawable.ic_vol_down, "Leiser", C.GREY, labelSp = 24f) { volume(AudioManager.ADJUST_LOWER) }.view,
                    Ui.lp(0, dp(130), 1f, dp(6)))
                r.addView(Ui.tile(this, R.drawable.ic_vol_up, "Lauter", C.GREY, labelSp = 24f) { volume(AudioManager.ADJUST_RAISE) }.view,
                    Ui.lp(0, dp(130), 1f, dp(6)))
                buttons.addView(r, Ui.lp())
                buttons.addView(Ui.tile(this, R.drawable.ic_call_end, "Auflegen", C.RED, labelSp = 28f, filled = true) {
                    doHangup()
                }.view, Ui.lp(MATCH, dp(170), 0f, dp(6)))
            }
        }
    }

    private fun volume(dir: Int) {
        getSystemService(AudioManager::class.java).adjustStreamVolume(
            AudioManager.STREAM_VOICE_CALL, dir, AudioManager.FLAG_SHOW_UI
        )
    }

    private fun duration(call: Call): String {
        val start = call.details.connectTimeMillis
        if (start <= 0) return ""
        val s = (System.currentTimeMillis() - start) / 1000
        return String.format("%d:%02d", s / 60, s % 60)
    }

    /** Bildschirm aus, wenn das Handy am Ohr ist. */
    private fun setProx(on: Boolean) {
        val w = prox ?: return
        if (on && !w.isHeld) w.acquire(60 * 60 * 1000L)
        if (!on && w.isHeld) w.release()
    }
}
