package com.culinary.plans
import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.culinary.MainActivity
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Each plan has an OS-owned alarm, restored after reboot and time-zone changes. */
object PlanReminderScheduler {
    private const val PREFS = "plan_time_reminders"
    private const val PREFIX = "plan:"
    private const val ACTION = "com.culinary.action.PLAN_TIME_REMINDER"
    private const val CHANNEL = "plan_time_reminders"
    private const val LEGACY_WORK_PREFIX = "plan-reminder-"

    fun schedule(
        context: Context,
        planId: String,
        title: String,
        date: String,
        time: String,
    ) {
        val app = context.applicationContext
        val normalized = time.trim()
        if (normalized.isBlank() || normalized == "不指定") {
            cancel(app, planId)
            return
        }
        val target =
            parseTarget(date, normalized) ?: run {
                cancel(app, planId)
                return
            }
        if (target <= System.currentTimeMillis()) {
            cancel(app, planId)
            return
        }
        app
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(
                key(planId),
                JSONObject()
                    .put("title", title)
                    .put("date", date.trim())
                    .put("time", normalized)
                    .toString(),
            ).commit()
        WorkManager.getInstance(app).cancelUniqueWork(LEGACY_WORK_PREFIX + planId)
        register(app, planId, target)
    }

    fun cancel(
        context: Context,
        planId: String,
    ) {
        val app = context.applicationContext
        app
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(key(planId))
            .apply()
        pending(app, planId, PendingIntent.FLAG_NO_CREATE)?.let {
            (app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(it)
            it.cancel()
        }
        WorkManager.getInstance(app).cancelUniqueWork(LEGACY_WORK_PREFIX + planId)
    }

    fun restoreAll(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.all.keys.filter { it.startsWith(PREFIX) }.forEach { entry ->
            val id = entry.removePrefix(PREFIX)
            val raw = prefs.getString(entry, null) ?: return@forEach
            runCatching {
                val obj = JSONObject(raw)
                val title = obj.optString("title")
                val date = obj.optString("date")
                val time = obj.optString("time")
                val target = parseTarget(date, time)
                when {
                    id.isBlank() || title.isBlank() || target == null -> prefs.edit().remove(entry).apply()
                    target <= System.currentTimeMillis() -> {
                        prefs.edit().remove(entry).commit()
                        showNotification(app, id, title, time)
                    }
                    else -> register(app, id, target)
                }
            }.onFailure { prefs.edit().remove(entry).apply() }
        }
    }

    internal fun showNotification(
        context: Context,
        id: String,
        title: String,
        time: String,
    ) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "计划提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                    description =
                        "制作计划和工作计划的执行时间提醒"
                },
            )
        }
        val open =
            PendingIntent.getActivity(
                context,
                id.hashCode(),
                Intent(context, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            NotificationCompat
                .Builder(context, CHANNEL)
                .setSmallIcon(com.culinary.R.drawable.ic_stat_notification)
                .setContentTitle("计划时间到了")
                .setContentText("现在是 $time，请开始：$title")
                .setStyle(NotificationCompat.BigTextStyle().bigText("现在是 $time，请开始执行「$title」。"))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
        manager.notify(id.hashCode(), notification)
    }

    private fun register(
        context: Context,
        id: String,
        target: Long,
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val alarm = pending(context, id, PendingIntent.FLAG_UPDATE_CURRENT)!!
        try {
            if (Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, alarm)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, alarm)
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, alarm)
        }
    }

    private fun pending(
        context: Context,
        id: String,
        flags: Int,
    ): PendingIntent? {
        val intent =
            Intent(context, PlanReminderReceiver::class.java)
                .setAction(ACTION)
                .setData(Uri.parse("misebase://plan-reminder/$id"))
                .putExtra(PlanReminderReceiver.EXTRA_ID, id)
        return PendingIntent.getBroadcast(context, id.hashCode(), intent, flags or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun parseTarget(
        date: String,
        time: String,
    ): Long? =
        runCatching {
            LocalDateTime
                .parse(date.trim() + "T" + time.trim(), DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        }.getOrNull()

    private fun key(id: String) = PREFIX + id
}

class PlanReminderReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent?,
    ) {
        val id = intent?.getStringExtra(EXTRA_ID).orEmpty()
        if (id.isBlank()) return
        val prefs = context.getSharedPreferences("plan_time_reminders", Context.MODE_PRIVATE)
        val key = "plan:" + id
        val obj = runCatching { prefs.getString(key, null)?.let { JSONObject(it) } }.getOrNull() ?: return
        if (prefs.edit().remove(key).commit()) {
            val title = obj.optString("title")
            if (title.isNotBlank()) {
                PlanReminderScheduler.showNotification(
                    context.applicationContext,
                    id,
                    title,
                    obj.optString("time"),
                )
            }
        }
    }

    companion object {
        const val EXTRA_ID = "plan_id"
    }
}

/** Retained to consume any legacy WorkManager request already queued by an older build. */
class PlanReminderWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(KEY_PLAN_ID).orEmpty()
        val title = inputData.getString(KEY_TITLE).orEmpty()
        if (id.isBlank() || title.isBlank()) return Result.failure()
        PlanReminderScheduler.showNotification(applicationContext, id, title, inputData.getString(KEY_TIME).orEmpty())
        return Result.success()
    }

    companion object {
        const val KEY_PLAN_ID = "plan_id"
        const val KEY_TITLE = "plan_title"
        const val KEY_TIME = "plan_time"
    }
}
