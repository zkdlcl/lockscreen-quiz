package com.example.lockscreenquiz

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 재부팅 후·앱 업데이트 후 서비스가 꺼진 채로 남지 않게 다시 켠다. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON" -> {
                if (ServiceStarter.isEnabled(context)) ServiceStarter.start(context)
            }
        }
    }
}
