package de.meintelefon.app

import android.Manifest
import android.app.Application
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifs.setup(this)
        Store.installTime(this)
    }
}

object Phone {
    fun has(c: Context, perm: String) = c.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED

    fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_LONG).show()

    fun call(c: Context, number: String) {
        val n = number.trim()
        if (n.isEmpty()) return
        if (!has(c, Manifest.permission.CALL_PHONE)) {
            toast(c, "Anrufen ist noch nicht erlaubt. Bitte in den Einstellungen die Berechtigungen erteilen.")
            return
        }
        val uri = Uri.fromParts("tel", n, null)
        try {
            c.getSystemService(TelecomManager::class.java).placeCall(uri, Bundle())
        } catch (e: Exception) {
            c.startActivity(Intent(Intent.ACTION_CALL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun nameFor(c: Context, number: String): String? {
        if (number.isBlank() || !has(c, Manifest.permission.READ_CONTACTS)) return null
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        return try {
            c.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: Exception) {
            null
        }
    }

    fun display(c: Context, number: String): String = nameFor(c, number) ?: number.ifBlank { "Unbekannte Nummer" }

    fun sendSms(c: Context, number: String, text: String): Boolean = try {
        val sm = c.getSystemService(SmsManager::class.java)
        sm.sendMultipartTextMessage(number, null, sm.divideMessage(text), null, null)
        true
    } catch (e: Exception) {
        false
    }

    private fun sameDay(a: Calendar, b: Calendar) =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

    /** „Heute 14:03“, „Gestern 09:12“ oder „Mo., 3. Nov. 18:00“. */
    fun time(t: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = t }
        val hm = SimpleDateFormat("HH:mm", Locale.GERMAN).format(Date(t))
        val today = Calendar.getInstance()
        val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        return when {
            sameDay(cal, today) -> "Heute $hm"
            sameDay(cal, yesterday) -> "Gestern $hm"
            else -> SimpleDateFormat("EEE, d. MMM HH:mm", Locale.GERMAN).format(Date(t))
        }
    }
}

data class CallEntry(val number: String, val name: String, val type: Int, val date: Long, val known: Boolean)

/** Anrufliste lesen. */
object CallLogs {
    fun recent(c: Context, max: Int): List<CallEntry> {
        if (!Phone.has(c, Manifest.permission.READ_CALL_LOG)) return emptyList()
        val out = ArrayList<CallEntry>()
        try {
            c.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.CACHED_NAME),
                null, null, "${CallLog.Calls.DATE} DESC"
            )?.use {
                while (it.moveToNext() && out.size < max) {
                    val number = it.getString(0) ?: ""
                    val cached = it.getString(3)?.takeIf { s -> s.isNotBlank() }
                    val name = cached ?: Phone.nameFor(c, number)
                    out.add(CallEntry(number, name ?: number.ifBlank { "Unbekannte Nummer" }, it.getInt(1), it.getLong(2), name != null))
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun missed(c: Context): Int {
        if (!Phone.has(c, Manifest.permission.READ_CALL_LOG)) return 0
        return try {
            c.contentResolver.query(
                CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls._ID),
                "${CallLog.Calls.TYPE}=? AND ${CallLog.Calls.NEW}=1",
                arrayOf(CallLog.Calls.MISSED_TYPE.toString()), null
            )?.use { it.count } ?: 0
        } catch (e: Exception) {
            0
        }
    }

    fun label(type: Int) = when (type) {
        CallLog.Calls.MISSED_TYPE -> "✗ Verpasst"
        CallLog.Calls.INCOMING_TYPE -> "↙ Angenommen"
        CallLog.Calls.OUTGOING_TYPE -> "↗ Selbst angerufen"
        CallLog.Calls.REJECTED_TYPE -> "✗ Abgelehnt"
        CallLog.Calls.BLOCKED_TYPE -> "Blockiert"
        else -> ""
    }
}

/** Was die App braucht, damit alles funktioniert. */
object Setup {
    val PERMS = arrayOf(
        Manifest.permission.CALL_PHONE,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.WRITE_CONTACTS,
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.WRITE_CALL_LOG,
        Manifest.permission.READ_SMS,
        Manifest.permission.RECEIVE_SMS,
        Manifest.permission.SEND_SMS,
        Manifest.permission.RECORD_AUDIO,
    ) + Photos.PERMS + (if (android.os.Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray())

    fun missing(c: Context) = PERMS.filter { !Phone.has(c, it) }
    fun hasRole(c: Context, role: String) = c.getSystemService(RoleManager::class.java).isRoleHeld(role)
    fun ready(c: Context) = missing(c).isEmpty() && hasRole(c, RoleManager.ROLE_DIALER)
}
