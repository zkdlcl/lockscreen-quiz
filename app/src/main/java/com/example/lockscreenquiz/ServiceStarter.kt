package com.example.lockscreenquiz

import android.content.Context
import android.content.Intent
import android.os.Build

/** 사용자가 켠 상태를 기억하고, 재부팅·앱 업데이트·앱 실행 때 서비스를 다시 띄운다. */
object ServiceStarter {
    private const val PREFS = "lockscreen_service"
    private const val KEY_ENABLED = "enabled"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun start(context: Context) {
        val intent = Intent(context, LockScreenService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (e: Exception) {
            // 백그라운드 시작 제한 등으로 실패하면 다음 앱 실행 때 다시 시도한다.
        }
    }
}
