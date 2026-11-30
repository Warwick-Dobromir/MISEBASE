package com.culinary.home

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.culinary.MainActivity
import com.culinary.R
import java.util.Locale

/**
 * 独立于计时页面的系统悬浮计时器。结束时由服务本身发布完成通知。
 * 倒计时以绝对结束时间计算，页面刷新频率不会影响计时精度。
 */
class TimerOverlayService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlay: View? = null
    private var expanded = false
    private var timeView: TextView? = null
    private var titleView: TextView? = null
    private var trashTarget: TextView? = null
    private var trashParams: WindowManager.LayoutParams? = null
    private var dragStartX = 0f
    private var dragStartY = 0f
    private var dragOriginX = 0
    private var dragOriginY = 0
    private var dragging = false
    private var moved = false
    private var overlayParams: WindowManager.LayoutParams? = null
    private var overlayRoot: LinearLayout? = null
    private var overlayIcon: TextView? = null

    private val tick = object : Runnable {
        override fun run() {
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val endAt = prefs.getLong(KEY_END_AT, 0L)
            if (endAt <= 0L) {
                if (!prefs.getBoolean(KEY_COMPLETED, false)) stopSelf()
                return
            }
            val remaining = ((endAt - System.currentTimeMillis() + 999L) / 1000L).toInt()
            if (remaining <= 0) {
                completeTimer()
                return
            }
            timeView?.text = formatTime(remaining)
            handler.postDelayed(this, 250L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW_OVERLAY -> {
                val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
                if (
                    prefs.getBoolean(KEY_OVERLAY_DISMISSED, false) ||
                    (!prefs.getBoolean(KEY_RUNNING, false) && !prefs.getBoolean(KEY_COMPLETED, false))
                ) {
                    removeOverlay()
                    return START_NOT_STICKY
                }
                prefs.edit().putBoolean(KEY_OVERLAY_VISIBLE, true).apply()
                if (Settings.canDrawOverlays(this)) showOverlay()
            }
            ACTION_HIDE_OVERLAY -> {
                val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
                prefs.edit().putBoolean(KEY_OVERLAY_VISIBLE, false).apply()
                removeOverlay()
                if (prefs.getBoolean(KEY_COMPLETED, false)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
            ACTION_COMPLETE -> {
                completeTimer()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_OVERLAY_VISIBLE, false).apply()
                val duration = intent.getIntExtra(EXTRA_DURATION, 0).coerceAtLeast(0)
                if (duration <= 0) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putLong(KEY_END_AT, intent.getLongExtra(EXTRA_END_AT, 0L).takeIf { it > 0L } ?: (System.currentTimeMillis() + duration * 1000L))
                    .putInt(KEY_DURATION, duration)
                    .putString(KEY_LABEL, intent.getStringExtra(EXTRA_LABEL).orEmpty())
                    .putBoolean(KEY_RUNNING, true)
                    .putBoolean(KEY_COMPLETED, false)
                    .putBoolean(KEY_OVERLAY_DISMISSED, false)
                    .apply()
            }
            ACTION_PAUSE -> {
                val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
                val left = (prefs.getLong(KEY_END_AT, 0L) - System.currentTimeMillis()).coerceAtLeast(0L)
                prefs.edit().putInt(KEY_REMAINING, ((left + 999L) / 1000L).toInt())
                    .putLong(KEY_END_AT, 0L).putBoolean(KEY_RUNNING, false).apply()
                cancelCompletionAlarm()
                removeOverlay()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RESUME -> {
                val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
                val seconds = prefs.getInt(KEY_REMAINING, 0)
                if (seconds <= 0) return START_NOT_STICKY
                prefs.edit().putLong(KEY_END_AT, intent.getLongExtra(EXTRA_END_AT, 0L).takeIf { it > 0L } ?: (System.currentTimeMillis() + seconds * 1000L))
                    .putBoolean(KEY_RUNNING, true).apply()
            }
            ACTION_STOP -> {
                cancelCompletionAlarm()
                clearState()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
                if (!prefs.getBoolean(KEY_RUNNING, false) && !prefs.getBoolean(KEY_COMPLETED, false)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }

        scheduleCompletionAlarm()
        if (
            getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_OVERLAY_VISIBLE, false) &&
            !getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_OVERLAY_DISMISSED, false) &&
            Settings.canDrawOverlays(this)
        ) {
            showOverlay()
        }
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_NOT_STICKY
    }

    private fun showOverlay() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (
            overlay != null ||
            !Settings.canDrawOverlays(this) ||
            prefs.getBoolean(KEY_OVERLAY_DISMISSED, false) ||
            !prefs.getBoolean(KEY_OVERLAY_VISIBLE, false)
        ) return
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(16), dp(10))
            background = rounded(Color.rgb(248, 246, 241), dp(28), Color.rgb(218, 211, 201))
            elevation = dp(8).toFloat()
        }
        val icon = TextView(this).apply {
            text = "◷"
            textSize = 21f
            setTextColor(Color.rgb(138, 38, 53))
            typeface = Typeface.DEFAULT_BOLD
        }
        timeView = TextView(this).apply {
            text = formatTime(remainingSeconds())
            textSize = 18f
            setTextColor(Color.rgb(42, 38, 34))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(dp(8), 0, 0, 0)
        }
        titleView = TextView(this).apply {
            text = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_LABEL, "").orEmpty()
            textSize = 11f
            setTextColor(Color.rgb(118, 93, 69))
        }
        root.addView(icon)
        root.addView(timeView)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(120)
        }
        overlay = root
        overlayRoot = root
        overlayIcon = icon
        overlayParams = params
        runCatching { windowManager?.addView(root, params) }
            .onFailure { overlay = null }
        attachOverlayTouch(root, icon, params, ::dp)
    }

    private fun expandOverlay(
        root: LinearLayout,
        icon: TextView,
        params: WindowManager.LayoutParams,
        dp: (Int) -> Int,
    ) {
        expanded = true
        root.removeAllViews()
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(18), dp(14), dp(18), dp(14))
        root.background = rounded(Color.rgb(248, 246, 241), dp(22), Color.rgb(218, 211, 201))
        val eyebrow = TextView(this).apply {
            text = "AVELOR TIMER"
            textSize = 10f
            letterSpacing = 0.14f
            setTextColor(Color.rgb(118, 93, 69))
        }
        val bigTime = TextView(this).apply {
            text = formatTime(remainingSeconds())
            textSize = 30f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(Color.rgb(42, 38, 34))
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
            tag = "expanded_time"
        }
        titleView = TextView(this).apply {
            text = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_LABEL, "").orEmpty()
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(118, 93, 69))
        }
        timeView = bigTime
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(eyebrow, LinearLayout.LayoutParams(0, dp(20), 1f))
        root.addView(header)
        root.addView(bigTime)
        if (!titleView?.text.isNullOrBlank()) root.addView(titleView)
        params.width = dp(220)
        params.height = WindowManager.LayoutParams.WRAP_CONTENT
        runCatching { windowManager?.updateViewLayout(root, params) }
        attachOverlayTouch(root, icon, params, dp)
    }

    private fun collapseOverlay(
        root: LinearLayout,
        icon: TextView,
        params: WindowManager.LayoutParams,
    ) {
        fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
        expanded = false
        root.removeAllViews()
        root.orientation = LinearLayout.HORIZONTAL
        root.gravity = Gravity.CENTER_VERTICAL
        root.setPadding(dp(14), dp(10), dp(16), dp(10))
        root.background = rounded(Color.rgb(248, 246, 241), dp(28), Color.rgb(218, 211, 201))
        val currentTime = timeView ?: TextView(this).also { timeView = it }
        currentTime.text = formatTime(remainingSeconds())
        currentTime.textSize = 18f
        currentTime.setTextColor(Color.rgb(42, 38, 34))
        currentTime.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        currentTime.setPadding(dp(8), 0, 0, 0)
        root.addView(icon)
        root.addView(currentTime)
        params.width = WindowManager.LayoutParams.WRAP_CONTENT
        params.height = WindowManager.LayoutParams.WRAP_CONTENT
        runCatching { windowManager?.updateViewLayout(root, params) }
        attachOverlayTouch(root, icon, params, ::dp)
    }

    private fun attachOverlayTouch(
        root: LinearLayout,
        icon: TextView,
        params: WindowManager.LayoutParams,
        dp: (Int) -> Int,
    ) {
        root.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_OUTSIDE -> {
                    if (expanded) collapseOverlay(root, icon, params)
                    true
                }
                MotionEvent.ACTION_DOWN -> {
                    dragStartX = event.rawX
                    dragStartY = event.rawY
                    dragOriginX = params.x
                    dragOriginY = params.y
                    dragging = true
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging) return@setOnTouchListener false
                    val dx = event.rawX - dragStartX
                    val dy = event.rawY - dragStartY
                    if (!moved && (kotlin.math.abs(dx) > dp(7) || kotlin.math.abs(dy) > dp(7))) {
                        moved = true
                        showTrashTarget(dp)
                    }
                    if (moved) {
                        val screenWidth = resources.displayMetrics.widthPixels
                        val screenHeight = resources.displayMetrics.heightPixels
                        val maxX = (screenWidth - view.width).coerceAtLeast(0)
                        val maxY = (screenHeight - view.height).coerceAtLeast(0)
                        val clampedDx = dx.coerceIn((dragOriginX - maxX).toFloat(), dragOriginX.toFloat())
                        val clampedDy = dy.coerceIn(-dragOriginY.toFloat(), (maxY - dragOriginY).toFloat())
                        // Move the view with a hardware transform during the gesture; commit the window position once on release.
                        view.translationX = clampedDx
                        view.translationY = clampedDy
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val wasDrag = moved
                    if (wasDrag && event.actionMasked == MotionEvent.ACTION_UP) {
                        val dx = event.rawX - dragStartX
                        val dy = event.rawY - dragStartY
                        val screenWidth = resources.displayMetrics.widthPixels
                        val screenHeight = resources.displayMetrics.heightPixels
                        val maxX = (screenWidth - view.width).coerceAtLeast(0)
                        val maxY = (screenHeight - view.height).coerceAtLeast(0)
                        val clampedDx = dx.coerceIn((dragOriginX - maxX).toFloat(), dragOriginX.toFloat())
                        val clampedDy = dy.coerceIn(-dragOriginY.toFloat(), (maxY - dragOriginY).toFloat())
                        if (!isOverTrash(event.rawX, event.rawY, dp)) {
                            params.x = (dragOriginX - clampedDx).toInt()
                            params.y = (dragOriginY + clampedDy).toInt()
                            view.translationX = 0f
                            view.translationY = 0f
                            try {
                                windowManager?.updateViewLayout(root, params)
                            } catch (_: IllegalArgumentException) {
                                // Ignore a release racing with overlay removal.
                            }
                        }
                    } else if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
                        view.translationX = 0f
                        view.translationY = 0f
                    }
                    dragging = false
                    if (wasDrag && event.actionMasked == MotionEvent.ACTION_UP && isOverTrash(event.rawX, event.rawY, dp)) {
                        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                            .putBoolean(KEY_OVERLAY_VISIBLE, false)
                            .putBoolean(KEY_OVERLAY_DISMISSED, true)
                            .apply()
                        removeOverlay()
                    } else if (!wasDrag && event.actionMasked == MotionEvent.ACTION_UP) {
                        if (expanded) {
                            openTimerPage()
                        } else if (getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_COMPLETED, false)) {
                            renderCompletedOverlay(root, icon, params, dp)
                        } else {
                            expandOverlay(root, icon, params, dp)
                        }
                    }
                    hideTrashTarget()
                    true
                }
                else -> false
            }
        }
    }

    private fun openTimerPage() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_OPEN_TIMER, true),
        )
    }

    private fun showTrashTarget(dp: (Int) -> Int) {
        if (trashTarget != null) return
        val target = TextView(this).apply {
            text = "⌫"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(138, 38, 53), dp(36), Color.rgb(138, 38, 53))
            elevation = dp(10).toFloat()
        }
        val params = WindowManager.LayoutParams(
            dp(64), dp(64),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(42)
        }
        runCatching { windowManager?.addView(target, params) }.onSuccess {
            trashTarget = target
            trashParams = params
        }
    }

    private fun isOverTrash(rawX: Float, rawY: Float, dp: (Int) -> Int): Boolean {
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels
        return kotlin.math.abs(rawX - width / 2f) <= dp(58) && rawY >= height - dp(120)
    }

    private fun hideTrashTarget() {
        trashTarget?.let { runCatching { windowManager?.removeView(it) } }
        trashTarget = null
        trashParams = null
    }

    private fun renderCompletedOverlay(
        root: LinearLayout,
        icon: TextView,
        params: WindowManager.LayoutParams,
        dp: (Int) -> Int,
    ) {
        expanded = true
        root.removeAllViews()
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER
        root.setPadding(dp(18), dp(14), dp(18), dp(14))
        root.background = rounded(Color.rgb(248, 246, 241), dp(22), Color.rgb(138, 38, 53))
        val label = TextView(this).apply {
            text = "AVELOR TIMER"
            textSize = 10f
            letterSpacing = 0.14f
            setTextColor(Color.rgb(118, 93, 69))
        }
        val ended = TextView(this).apply {
            text = "计时已结束，请点击返回"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(42, 38, 34))
            setPadding(0, dp(8), 0, 0)
        }
        root.addView(label)
        root.addView(ended)
        params.width = dp(236)
        params.height = WindowManager.LayoutParams.WRAP_CONTENT
        runCatching { windowManager?.updateViewLayout(root, params) }
        attachOverlayTouch(root, icon, params, dp)
    }

    private fun removeOverlay() {
        overlay?.let { runCatching { windowManager?.removeView(it) } }
        hideTrashTarget()
        overlay = null
        overlayRoot = null
        overlayIcon = null
        overlayParams = null
        timeView = null
        titleView = null
        expanded = false
    }

    private fun completeTimer() {
        cancelCompletionAlarm()
        val label = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_LABEL, "").orEmpty()
        val notification = NotificationCompat.Builder(this, COMPLETE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle("计时已完成")
            .setContentText(if (label.isBlank()) "计时结束，请检查当前烹饪状态。" else "$label · 计时已结束")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 721, Intent(this, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(EXTRA_OPEN_TIMER, true),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            ).build()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(COMPLETE_NOTIFICATION_ID, notification)
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        prefs.edit()
            .putLong(KEY_END_AT, 0L)
            .putBoolean(KEY_RUNNING, false)
            .putBoolean(KEY_COMPLETED, true)
            .putInt(KEY_REMAINING, 0)
            .apply()
        overlayRoot?.let { root ->
            val icon = overlayIcon
            val params = overlayParams
            if (icon != null && params != null && expanded) collapseOverlay(root, icon, params)
        }
        if (
            prefs.getBoolean(KEY_OVERLAY_VISIBLE, false) &&
            !prefs.getBoolean(KEY_OVERLAY_DISMISSED, false) &&
            Settings.canDrawOverlays(this) &&
            overlay == null
        ) {
            showOverlay()
        } else if (!prefs.getBoolean(KEY_OVERLAY_VISIBLE, false)) {
            stopSelf()
        }
    }

    private fun scheduleCompletionAlarm() {
        val endAt = getSharedPreferences(PREFS, MODE_PRIVATE).getLong(KEY_END_AT, 0L)
        if (endAt <= 0L) return
        val alarmManager = getSystemService(ALARM_SERVICE) as AlarmManager
        val pending = completionPendingIntent()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, pending)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, pending)
            }
        }.onFailure {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, pending)
        }
    }

    private fun cancelCompletionAlarm() {
        val alarmManager = getSystemService(ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(completionPendingIntent())
    }

    private fun completionPendingIntent(): PendingIntent =
        PendingIntent.getBroadcast(
            this,
            723,
            Intent(this, TimerCompletionReceiver::class.java)
                .setAction(TimerCompletionReceiver.ACTION_COMPLETE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle("AVELOR 烹饪计时")
            .setContentText("计时任务正在运行")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 720, Intent(this, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(EXTRA_OPEN_TIMER, true),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            ).build()

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "计时器", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "计时运行期间保持后台任务；结束时发送完成提醒"
                },
            )
            manager.createNotificationChannel(
                NotificationChannel(COMPLETE_CHANNEL_ID, "计时完成", NotificationManager.IMPORTANCE_HIGH),
            )
        }
    }

    private fun rounded(fill: Int, radius: Int, stroke: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = radius.toFloat()
        setStroke((resources.displayMetrics.density).toInt().coerceAtLeast(1), stroke)
    }

    private fun remainingSeconds(): Int {
        val end = getSharedPreferences(PREFS, MODE_PRIVATE).getLong(KEY_END_AT, 0L)
        return ((end - System.currentTimeMillis() + 999L) / 1000L).toInt().coerceAtLeast(0)
    }

    private fun clearState() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putLong(KEY_END_AT, 0L)
            .putBoolean(KEY_RUNNING, false)
            .putBoolean(KEY_COMPLETED, false)
            .putBoolean(KEY_OVERLAY_VISIBLE, false)
            .putBoolean(KEY_OVERLAY_DISMISSED, false)
            .putInt(KEY_REMAINING, 0)
            .putInt(KEY_DURATION, 0)
            .apply()
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        removeOverlay()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val PREFS = "avelor_timer_runtime"
        const val KEY_END_AT = "end_at"
        const val KEY_DURATION = "duration"
        const val KEY_REMAINING = "remaining"
        const val KEY_RUNNING = "running"
        const val KEY_LABEL = "label"
        const val KEY_OVERLAY_VISIBLE = "overlay_visible"
        const val KEY_OVERLAY_DISMISSED = "overlay_dismissed"
        const val KEY_COMPLETED = "completed"
        const val EXTRA_OPEN_TIMER = "open_timer"
        private const val EXTRA_DURATION = "duration_seconds"
        private const val EXTRA_LABEL = "timer_label"
        private const val EXTRA_END_AT = "end_at_millis"
        private const val CHANNEL_ID = "avelor_timer_running"
        private const val COMPLETE_CHANNEL_ID = "avelor_timer_complete"
        private const val NOTIFICATION_ID = 721
        private const val COMPLETE_NOTIFICATION_ID = 722
        private const val ACTION_SHOW_OVERLAY = "com.culinary.timer.SHOW_OVERLAY"
        private const val ACTION_HIDE_OVERLAY = "com.culinary.timer.HIDE_OVERLAY"
        private const val ACTION_COMPLETE = "com.culinary.timer.COMPLETE_SERVICE"
        private const val ACTION_START = "com.culinary.timer.START"
        private const val ACTION_PAUSE = "com.culinary.timer.PAUSE"
        private const val ACTION_RESUME = "com.culinary.timer.RESUME"
        private const val ACTION_STOP = "com.culinary.timer.STOP"

        fun start(context: Context, seconds: Int, label: String = "", endAtMillis: Long = 0L) =
            command(context, ACTION_START) {
                putExtra(EXTRA_DURATION, seconds)
                putExtra(EXTRA_LABEL, label)
                putExtra(EXTRA_END_AT, endAtMillis)
            }
        fun pause(context: Context) = command(context, ACTION_PAUSE)
        fun resume(context: Context, endAtMillis: Long = 0L) = command(context, ACTION_RESUME) {
            putExtra(EXTRA_END_AT, endAtMillis)
        }
        fun stop(context: Context) = command(context, ACTION_STOP)
        fun complete(context: Context) = command(context, ACTION_COMPLETE)
        fun showOverlay(context: Context) = command(context, ACTION_SHOW_OVERLAY)
        fun hideOverlay(context: Context) = command(context, ACTION_HIDE_OVERLAY)

        private inline fun command(context: Context, action: String, extras: Intent.() -> Unit = {}) {
            val intent = Intent(context, TimerOverlayService::class.java).setAction(action).apply(extras)
            context.startService(intent)
        }
    }
}

private fun formatTime(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return if (h > 0) String.format(Locale.ROOT, "%02d:%02d:%02d", h, m, s)
    else String.format(Locale.ROOT, "%02d:%02d", m, s)
}
