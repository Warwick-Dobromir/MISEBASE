package com.culinary.startup

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** 每日 05:00 刷新日历情境；独立于库存效期提醒。 */
object StartupCalendarScheduler {
    private const val REQUEST_CODE = 5205
    private const val WORK_NAME = "startup-calendar-refresh"
    private const val FALLBACK_WORK_NAME = "startup-calendar-refresh-fallback"

    fun ensureScheduled(context: Context) {
        val appContext = context.applicationContext
        val now = LocalDateTime.now()
        val todayTarget = now.toLocalDate().atTime(5, 0)
        val target = if (now.isBefore(todayTarget)) todayTarget else todayTarget.plusDays(1)
        val triggerAt = target.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent =
            Intent(appContext, StartupCalendarRefreshReceiver::class.java)
                .setAction(ACTION_REFRESH)
        val pending =
            PendingIntent.getBroadcast(
                appContext,
                REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        alarmManager.cancel(pending)
        val exactAllowed =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
        if (exactAllowed) {
            runCatching {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            }.onFailure {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            }
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        }
        // WorkManager 作为持久化兜底；AlarmManager 负责尽量贴近 05:00。
        val delay = (triggerAt - System.currentTimeMillis()).coerceAtLeast(0L)
        val fallback =
            OneTimeWorkRequestBuilder<StartupCalendarRefreshWorker>()
                .setInputData(Data.Builder().putBoolean(StartupCalendarRefreshWorker.KEY_FORCE, false).build())
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            FALLBACK_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            fallback,
        )
    }

    fun enqueueRefresh(
        context: Context,
        force: Boolean,
    ) {
        val request =
            OneTimeWorkRequestBuilder<StartupCalendarRefreshWorker>()
                .setInputData(Data.Builder().putBoolean(StartupCalendarRefreshWorker.KEY_FORCE, force).build())
                .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    private const val ACTION_REFRESH = "com.culinary.action.STARTUP_CALENDAR_REFRESH"
}

class StartupCalendarRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent?,
    ) {
        StartupCalendarScheduler.ensureScheduled(context.applicationContext)
        StartupCalendarScheduler.enqueueRefresh(context.applicationContext, force = true)
    }
}

class StartupCalendarRefreshWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        return try {
            val force = inputData.getBoolean(KEY_FORCE, false)
            if (!force && StartupGreetingProvider.hasCacheForToday(applicationContext)) {
                return Result.success()
            }
            StartupGreetingProvider.refreshCache(applicationContext)
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val KEY_FORCE = "force_calendar_refresh"
    }
}
