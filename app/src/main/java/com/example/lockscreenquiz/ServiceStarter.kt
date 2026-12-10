package com.example.lockscreenquiz

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** 사용자가 켠 상태를 기억하고, 죽으면 알람으로 서비스를 다시 띄운다. */
object ServiceStarter {
    private const val PREFS = "lockscreen_service"
    private const val KEY_ENABLED = "enabled"
    private const val REQUEST_RESTART = 1001
    const val WATCHDOG_MS = 3 * 60 * 1000L

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (!enabled) cancelRestart(context)
    }

    fun isServiceRunning(context: Context): Boolean {
        if (LockScreenService.isAlive()) return true
        val manager = context.getSystemService(ActivityManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        return manager.getRunningServices(Int.MAX_VALUE).any {
            it.service.className == LockScreenService::class.java.name
        }
    }

    fun start(context: Context) {
        val intent = Intent(context, LockScreenService::class.java)
        LockScreenService.markStarting()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (e: Exception) {
            // 백그라운드에서 포그라운드 서비스 시작이 막히면 알람으로 넘긴다.
            LockScreenService.markStopped()
            scheduleRestart(context, 5_000)
        }
    }

    fun ensureRunning(context: Context) {
        if (!isEnabled(context)) return
        if (!isServiceRunning(context)) start(context)
    }

    fun stop(context: Context) {
        setEnabled(context, false)
        context.stopService(Intent(context, LockScreenService::class.java))
    }

    fun scheduleRestart(context: Context, delayMs: Long) {
        if (!isEnabled(context)) return
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        val whenAt = System.currentTimeMillis() + delayMs.coerceAtLeast(1_000)
        val pending = restartPending(context)
        try {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarm.canScheduleExactAlarms()
            } else {
                true
            }
            if (canExact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenAt, pending)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenAt, pending)
            } else {
                alarm.setExact(AlarmManager.RTC_WAKEUP, whenAt, pending)
            }
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenAt, pending)
            }
        }
    }

    fun cancelRestart(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        alarm.cancel(restartPending(context))
    }

    fun openAggressiveBatterySettings(context: Context) {
        val candidates = listOf(
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
            ComponentName("com.samsung.android.sm", "com.samsung.android.sm.ui.battery.BatteryActivity"),
            ComponentName("com.samsung.android.sm", "com.samsung.android.sm.battery.ui.BatteryActivity")
        )
        for (component in candidates) {
            val intent = Intent().setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(context.packageManager) == null) continue
            try {
                context.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
        context.startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun restartPending(context: Context): PendingIntent {
        val intent = Intent(context, ServiceRestartReceiver::class.java)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, REQUEST_RESTART, intent, flags)
    }
}
