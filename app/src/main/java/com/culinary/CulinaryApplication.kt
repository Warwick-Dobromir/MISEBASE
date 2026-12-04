package com.culinary

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import com.culinary.crash.CrashLogWriter
import com.culinary.plans.PlanReminderScheduler
import com.culinary.settings.ExpiryAlertStore
import com.culinary.settings.ExpiryReminderScheduler
import com.culinary.startup.StartupCalendarScheduler
import com.culinary.startup.StartupGreetingProvider
import dagger.hilt.android.HiltAndroidApp
import timber.log.Timber
import javax.inject.Inject

/**
 * 应用入口。
 *
 * 阶段 1 只建立 Hilt 根组件；启动流程、日志与恢复编排在阶段 6 实现（R01 §9）。
 * 这里不写任何业务规则（A03A §4.1）。
 */
@HiltAndroidApp
class CulinaryApplication : Application() {
    private var calendarObserver: ContentObserver? = null

    @Inject
    lateinit var crashLogWriter: CrashLogWriter

    override fun onCreate() {
        super.onCreate()
        ExpiryAlertStore.initialize(this)
        ExpiryReminderScheduler.ensureScheduled(this)
        PlanReminderScheduler.restoreAll(this)
        StartupCalendarScheduler.ensureScheduled(this)
        if (StartupGreetingProvider.hasCalendarPermission(this) &&
            !StartupGreetingProvider.hasCacheForToday(this)
        ) {
            StartupCalendarScheduler.enqueueRefresh(this, force = true)
        }
        registerCalendarObserver()
        Timber.plant(Timber.DebugTree())
        Thread.setDefaultUncaughtExceptionHandler(
            crashLogWriter.install(Thread.getDefaultUncaughtExceptionHandler()),
        )
    }

    private fun registerCalendarObserver() {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    StartupCalendarScheduler.enqueueRefresh(this@CulinaryApplication, force = true)
                }
            }
        calendarObserver = observer
        contentResolver.registerContentObserver(CalendarContract.Events.CONTENT_URI, true, observer)
        contentResolver.registerContentObserver(CalendarContract.Calendars.CONTENT_URI, true, observer)
    }
}
