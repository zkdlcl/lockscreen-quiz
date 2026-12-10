package com.example.lockscreenquiz

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 알람이 울리면, 사용자가 켜 둔 경우에만 포그라운드 서비스를 다시 띄운다. */
class ServiceRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (!ServiceStarter.isEnabled(context)) return
        ServiceStarter.start(context)
    }
}
