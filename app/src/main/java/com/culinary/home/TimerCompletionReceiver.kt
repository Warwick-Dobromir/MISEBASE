package com.culinary.home

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.culinary.MainActivity
import com.culinary.R

/** 由系统闹钟唤醒，确保设备休眠期间也能触发计时完成通知。 */
class TimerCompletionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_COMPLETE) return
        val prefs = context.getSharedPreferences(TimerOverlayService.PREFS, Context.MODE_PRIVATE)
        val endAt = prefs.getLong(TimerOverlayService.KEY_END_AT, 0L)
        if (endAt == 0L || endAt > System.currentTimeMillis() + 1_000L) return
        val label = prefs.getString(TimerOverlayService.KEY_LABEL, "").orEmpty()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "计时完成", NotificationManager.IMPORTANCE_HIGH),
            )
        }
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(TimerOverlayService.EXTRA_OPEN_TIMER, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_notification)
                .setContentTitle("计时已完成")
                .setContentText(if (label.isBlank()) "计时结束，请检查当前烹饪状态。" else "$label · 计时已结束")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build(),
        )
        prefs.edit().putLong(TimerOverlayService.KEY_END_AT, 0L)
            .putBoolean(TimerOverlayService.KEY_RUNNING, false)
            .putInt(TimerOverlayService.KEY_REMAINING, 0).apply()
        context.stopService(Intent(context, TimerOverlayService::class.java))
    }

    companion object {
        const val ACTION_COMPLETE = "com.culinary.timer.COMPLETE"
        const val NOTIFICATION_ID = 722
        const val CHANNEL_ID = "avelor_timer_complete"
    }
}
