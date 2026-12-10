package com.example.lockscreenquiz

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.util.concurrent.atomic.AtomicBoolean

class LockScreenService : Service() {
    private var screenReceiver: ScreenReceiver? = null

    override fun onCreate() {
        super.onCreate()
        // 포그라운드 알림을 가장 먼저 띄워야 시작 제한에 걸리지 않는다.
        startForegroundServiceNotification()
        registerScreenReceiver()
        running.set(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundServiceNotification()
        if (screenReceiver == null) registerScreenReceiver()
        running.set(true)
        if (ServiceStarter.isEnabled(this)) {
            ServiceStarter.scheduleRestart(this, ServiceStarter.WATCHDOG_MS)
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (ServiceStarter.isEnabled(this)) {
            ServiceStarter.scheduleRestart(this, 3_000)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        running.set(false)
        unregisterScreenReceiver()
        if (ServiceStarter.isEnabled(this)) {
            ServiceStarter.scheduleRestart(this, 3_000)
        }
        super.onDestroy()
    }

    private fun startForegroundServiceNotification() {
        val channelId = CHANNEL_ID
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "잠금화면 퀴즈",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "이 알림이 떠 있어야 화면을 켤 때 퀴즈가 나옵니다. 알림을 끄거나 앱을 강제 종료하면 퀴즈가 멈춥니다."
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("잠금화면 퀴즈 켜짐")
            .setContentText("화면을 켤 때 문제가 나옵니다. 이 알림을 지우지 마세요.")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(openApp)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun registerScreenReceiver() {
        if (screenReceiver != null) return
        val receiver = ScreenReceiver()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // 화면 켜짐은 시스템만 보낼 수 있다. 안드로이드 14는 이 플래그가 없으면 등록이 실패한다.
                registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(receiver, filter)
            }
            screenReceiver = receiver
        } catch (e: Exception) {
            screenReceiver = null
        }
    }

    private fun unregisterScreenReceiver() {
        val receiver = screenReceiver ?: return
        screenReceiver = null
        try {
            unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "lockscreen_quiz_channel_v2"
        private const val NOTIFICATION_ID = 1
        private val running = AtomicBoolean(false)

        fun isAlive(): Boolean = running.get()

        fun markStarting() {
            running.set(true)
        }

        fun markStopped() {
            running.set(false)
        }
    }
}
