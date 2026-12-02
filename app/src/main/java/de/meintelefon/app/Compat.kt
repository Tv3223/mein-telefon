package de.meintelefon.app

import android.content.Context
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager
import android.telecom.Call

/** Kleine Helfer, damit die App auch auf älteren Handys (ab Android 11) läuft. */
object Compat {
    @Suppress("DEPRECATION")
    fun state(call: Call): Int = if (Build.VERSION.SDK_INT >= 31) call.details.state else call.state

    @Suppress("DEPRECATION")
    fun vibrator(c: Context): Vibrator =
        if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java).defaultVibrator
        else c.getSystemService(Vibrator::class.java)
}
