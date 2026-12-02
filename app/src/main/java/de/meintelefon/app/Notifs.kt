package de.meintelefon.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telecom.Call
import android.telecom.TelecomManager

object Notifs {
    const val CH_CALL = "anrufe"
    const val CH_MISSED = "verpasst"
    const val CH_SMS = "nachrichten"
    const val CH_ALARM = "wecker"
    const val ID_CALL = 2
    const val ID_ALARM = 3
    const val ID_MISSED = 4
    const val ID_SERVICE = 5
    const val CH_SERVICE = "dienst"

    fun setup(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_CALL, "Laufende Anrufe", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null); enableVibration(false)
            }
        )
        nm.createNotificationChannel(NotificationChannel(CH_SERVICE, "Hintergrund-Dienst", NotificationManager.IMPORTANCE_MIN))
        nm.createNotificationChannel(NotificationChannel(CH_MISSED, "Verpasste Anrufe", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_SMS, "Nachrichten", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(
            NotificationChannel(CH_ALARM, "Wecker", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null); enableVibration(false)
            }
        )
    }

    fun notify(c: Context, id: Int, n: Notification) {
        try {
            c.getSystemService(NotificationManager::class.java).notify(id, n)
        } catch (_: SecurityException) {
        }
    }

    fun cancel(c: Context, id: Int) = c.getSystemService(NotificationManager::class.java).cancel(id)

    fun updateCall(c: Context) {
        val call = CallManager.current
        if (call == null || Compat.state(call) == Call.STATE_DISCONNECTED) {
            cancel(c, ID_CALL); return
        }
        val pi = PendingIntent.getActivity(
            c, 0, Intent(c, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val ringing = Compat.state(call) == Call.STATE_RINGING
        val name = Phone.display(c, CallManager.number(call))
        val b = Notification.Builder(c, CH_CALL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(if (ringing) "Anruf von $name" else "Gespräch mit $name")
            .setContentText("Zum Öffnen tippen")
            .setContentIntent(pi)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_CALL)
        if (ringing) b.setFullScreenIntent(pi, true)
        notify(c, ID_CALL, b.build())
    }
}

/** Neue SMS: Benachrichtigung mit Name und Text. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(i) ?: return
        if (msgs.isEmpty()) return
        val from = msgs[0].displayOriginatingAddress ?: return
        val body = msgs.joinToString("") { it.displayMessageBody ?: "" }
        val name = Phone.display(c, from)
        val pi = PendingIntent.getActivity(
            c, from.hashCode(),
            Intent(c, ThreadActivity::class.java).putExtra("address", from)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(c, Notifs.CH_SMS)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Nachricht von $name")
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .build()
        Notifs.notify(c, from.hashCode(), n)
    }
}

/** Android meldet verpasste Anrufe an die Standard-Telefon-App. */
class MissedCallReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val count = i.getIntExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, 0)
        if (count <= 0) {
            Notifs.cancel(c, Notifs.ID_MISSED); return
        }
        val number = i.getStringExtra(TelecomManager.EXTRA_NOTIFICATION_PHONE_NUMBER) ?: ""
        val pi = PendingIntent.getActivity(
            c, 4, Intent(c, CallLogActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (count == 1) "Verpasster Anruf" else "$count verpasste Anrufe"
        val text = if (count == 1) "von ${Phone.display(c, number)}" else "Zum Ansehen tippen"
        val n = Notification.Builder(c, Notifs.CH_MISSED)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_MISSED_CALL)
            .build()
        Notifs.notify(c, Notifs.ID_MISSED, n)
    }
}
