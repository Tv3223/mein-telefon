package de.meintelefon.app

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Welche Apps gerade eine Benachrichtigung haben – deren Kacheln blinken rot,
 * so lange, bis die Benachrichtigung oben gelesen oder weggewischt wurde.
 */
object NotifState {
    /** Alle Apps mit einer (wegwischbaren) Benachrichtigung. */
    val packages = mutableSetOf<String>()

    /** Nur Nachrichten, Anrufe, E-Mails (keine Werbung, keine Updates). */
    val important = mutableSetOf<String>()
    var listener: (() -> Unit)? = null

    /** Neue Nachrichten der SMS-App aus der Benachrichtigungsleiste (auch Chat/RCS, die keine App lesen kann). */
    class ChatNote(val title: String, val text: String, val time: Long, val open: android.app.PendingIntent?)

    @Volatile var chats: List<ChatNote> = emptyList()

    /** Ist der Dienst gerade mit Android verbunden? */
    @Volatile var connected = false
}

class NotifListener : NotificationListenerService() {
    override fun onListenerConnected() {
        NotifState.connected = true
        refresh()
    }

    override fun onListenerDisconnected() {
        NotifState.connected = false
        NotifState.packages.clear()
        NotifState.important.clear()
        NotifState.listener?.invoke()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification) = refresh()

    private fun isImportant(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification
        if (n.category in setOf(
                Notification.CATEGORY_MESSAGE, Notification.CATEGORY_CALL, Notification.CATEGORY_MISSED_CALL,
                Notification.CATEGORY_EMAIL, Notification.CATEGORY_SOCIAL,
            )
        ) return true
        return n.extras?.containsKey(Notification.EXTRA_MESSAGES) == true
    }

    private fun refresh() {
        val list = try {
            activeNotifications.filter { !it.isOngoing && it.isClearable && it.packageName != packageName }
        } catch (_: Exception) {
            emptyList()
        }
        val smsApp = try { android.provider.Telephony.Sms.getDefaultSmsPackage(this) } catch (_: Exception) { null }
        NotifState.chats = list.filter { it.packageName == smsApp && (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 }
            .mapNotNull { sbn ->
                val ex = sbn.notification.extras ?: return@mapNotNull null
                val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return@mapNotNull null
                val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: ""
                NotifState.ChatNote(title, text, sbn.postTime, sbn.notification.contentIntent)
            }.sortedByDescending { it.time }
        val all = list.map { it.packageName }.toSet()
        val imp = list.filter { isImportant(it) }.map { it.packageName }.toSet()
        if (all != NotifState.packages || imp != NotifState.important) {
            NotifState.packages.clear(); NotifState.packages.addAll(all)
            NotifState.important.clear(); NotifState.important.addAll(imp)
            NotifState.listener?.invoke()
        }
    }
}
