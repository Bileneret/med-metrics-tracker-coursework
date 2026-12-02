package com.bileneret.cycletracker.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.annotation.Keep

/**
 * Псевдонім-приймач для сумісності із зовнішніми тестовими broadcast-командами ADB
 * (наприклад, `adb shell am broadcast -a com.bileneret.cycletracker.ACTION_BBT_ALARM -n com.bileneret.cycletracker/.receivers.BbtAlarmReceiver`).
 */
@Keep
class BbtAlarmReceiver : BroadcastReceiver() {
    private val delegate = com.bileneret.cycletracker.services.BbtAlarmReceiver()

    override fun onReceive(context: Context, intent: Intent) {
        delegate.onReceive(context, intent)
    }
}
