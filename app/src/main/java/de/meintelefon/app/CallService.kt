package de.meintelefon.app

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.OutcomeReceiver
import android.os.VibrationEffect
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.os.Vibrator
import android.os.VibratorManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.VideoProfile

/** Android meldet hier jeden Anruf, sobald „Mein Telefon“ die Standard-Telefon-App ist. */
class CallService : InCallService() {
    override fun onCreate() {
        super.onCreate()
        CallManager.service = this
    }

    override fun onDestroy() {
        CallManager.stopRing()
        if (CallManager.service === this) CallManager.service = null
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) = CallManager.add(this, call)
    override fun onCallRemoved(call: Call) = CallManager.remove(call)

    @Deprecated("still delivered on all versions")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) = CallManager.changed()

    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        CallManager.endpoint = callEndpoint
        CallManager.changed()
    }

    override fun onAvailableCallEndpointsChanged(availableEndpoints: MutableList<CallEndpoint>) {
        CallManager.endpoints = availableEndpoints.toList()
        CallManager.changed()
    }
}

object CallManager {
    var service: CallService? = null
    private val calls = mutableListOf<Call>()
    val listeners = mutableSetOf<() -> Unit>()
    private var ringing = false
    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null

    /** Klingelnder Anruf hat Vorrang, sonst der laufende. */
    val current: Call?
        get() = calls.firstOrNull { Compat.state(it) == Call.STATE_RINGING }
            ?: calls.firstOrNull { Compat.state(it) != Call.STATE_DISCONNECTED }
            ?: calls.lastOrNull()

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) = update()
        override fun onDetailsChanged(call: Call, details: Call.Details) = changed()
    }

    fun add(s: CallService, call: Call) {
        service = s
        calls.add(call)
        call.registerCallback(callback)
        update()
        s.startActivity(Intent(s, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun remove(call: Call) {
        call.unregisterCallback(callback)
        calls.remove(call)
        if (calls.isEmpty()) endpoint = null
        update()
    }

    fun changed() = listeners.toList().forEach { it() }

    private fun update() {
        val s = service ?: return
        if (calls.any { Compat.state(it) == Call.STATE_RINGING }) startRing(s) else stopRing()
        Notifs.updateCall(s)
        changed()
    }

    fun number(call: Call): String = call.details.handle?.schemeSpecificPart ?: ""

    fun answer() = current?.answer(VideoProfile.STATE_AUDIO_ONLY)
    fun reject() = current?.reject(false, null)
    fun hangup() = current?.disconnect()

    /** Aktueller Audio-Ausgang (Android 14+). */
    var endpoint: CallEndpoint? = null
    var endpoints: List<CallEndpoint> = emptyList()

    @Suppress("DEPRECATION")
    fun isSpeaker(): Boolean {
        if (Build.VERSION.SDK_INT >= 34) endpoint?.let { return it.endpointType == CallEndpoint.TYPE_SPEAKER }
        return service?.callAudioState?.route == CallAudioState.ROUTE_SPEAKER
    }

    @Suppress("DEPRECATION")
    fun toggleSpeaker() {
        val s = service ?: return
        val toSpeaker = !isSpeaker()
        if (Build.VERSION.SDK_INT >= 34 && endpoints.isNotEmpty()) {
            val target = if (toSpeaker) endpoints.firstOrNull { it.endpointType == CallEndpoint.TYPE_SPEAKER }
            else endpoints.firstOrNull { it.endpointType == CallEndpoint.TYPE_BLUETOOTH }
                ?: endpoints.firstOrNull { it.endpointType == CallEndpoint.TYPE_WIRED_HEADSET }
                ?: endpoints.firstOrNull { it.endpointType == CallEndpoint.TYPE_EARPIECE }
            if (target != null) {
                s.requestCallEndpointChange(target, s.mainExecutor, object : OutcomeReceiver<Void, CallEndpointException> {
                    override fun onResult(result: Void?) = changed()
                    override fun onError(error: CallEndpointException) {
                        s.setAudioRoute(if (toSpeaker) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE)
                    }
                })
                return
            }
        }
        s.setAudioRoute(if (toSpeaker) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE)
    }

    private fun startRing(c: Context) {
        if (ringing) return
        ringing = true
        val am = c.getSystemService(AudioManager::class.java)
        if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            val uri = RingtoneManager.getActualDefaultRingtoneUri(c, RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(c, uri)?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                isLooping = true
                play()
            }
        }
        if (am.ringerMode != AudioManager.RINGER_MODE_SILENT) {
            vibrator = Compat.vibrator(c).apply {
                vibrate(VibrationEffect.createWaveform(longArrayOf(0, 1000, 1000), 0))
            }
        }
    }

    fun stopRing() {
        ringing = false
        ringtone?.stop(); ringtone = null
        vibrator?.cancel(); vibrator = null
    }
}
