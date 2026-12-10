package com.example.lockscreenquiz

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ScreenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_SCREEN_ON) return
        if (!ServiceStarter.isEnabled(context)) return
        val quizIntent = Intent(context, QuizActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        try {
            context.startActivity(quizIntent)
        } catch (_: Exception) {
            // '다른 앱 위에 표시'가 꺼져 있으면 잠금화면 위에서 액티비티를 열 수 없다.
        }
    }
}
