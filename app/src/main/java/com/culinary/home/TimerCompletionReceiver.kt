package com.culinary.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 系统闹钟只负责唤醒计时服务；完成状态、悬浮窗与通知由服务统一维护。 */
class TimerCompletionReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent?,
    ) {
        if (intent?.action != ACTION_COMPLETE) return
        val prefs = context.getSharedPreferences(TimerOverlayService.PREFS, Context.MODE_PRIVATE)
        val endAt = prefs.getLong(TimerOverlayService.KEY_END_AT, 0L)
        if (endAt == 0L || endAt > System.currentTimeMillis() + 1_000L) return
        TimerOverlayService.complete(context)
    }

    companion object {
        const val ACTION_COMPLETE = "com.culinary.timer.COMPLETE"
    }
}
