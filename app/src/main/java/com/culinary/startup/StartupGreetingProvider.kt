package com.culinary.startup

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale

/**
 * 本地情境问候资源库。
 *
 * 不创建 Room 表、不联网。按本地时间段与设备日历情境选句；
 * 日历不可读时回退到星期规则。样式参数为未来设置页预留。
 */
object StartupGreetingProvider {
    private const val PREFERENCES_NAME = "startup_greeting_history"
    private const val KEY_LAST_GREETING = "last_greeting_id"

    internal fun choose(
        context: Context,
        now: ZonedDateTime = ZonedDateTime.now(),
        style: GreetingStyle = GreetingStyle.PROFESSIONAL,
    ): String {
        // 启动阶段只读取轻量本地缓存，不在开屏期间访问 Calendar Provider。
        val date = now.toLocalDate()
        val dayType = cachedDayType(context, date) ?: classifyDay(date, emptyList())
        val segment = GreetingTimeSegment.fromHour(now.hour)
        val options = optionsFor(dayType, segment, style)
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val selected = chooseOption(options, preferences.getString(KEY_LAST_GREETING, null))
        preferences.edit().putString(KEY_LAST_GREETING, selected.id).apply()
        return selected.text
    }

    internal fun hasCalendarPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    internal fun hasCacheForToday(
        context: Context,
        date: LocalDate = LocalDate.now(),
    ): Boolean = cachedDayType(context, date) != null

    /** 由后台刷新任务调用；数据未变化时不写缓存，避免制造无意义更新。 */
    internal fun refreshCache(
        context: Context,
        date: LocalDate = LocalDate.now(),
    ): Boolean {
        if (!hasCalendarPermission(context)) return false

        val events = readCalendarEvents(context, date)
        val dayType = classifyDay(date, events)
        val fingerprint =
            events
                .map { it.title + "\u001f" + it.calendarName }
                .sorted()
                .joinToString("\n")
        val preferences = context.getSharedPreferences(CALENDAR_CACHE_PREFERENCES, Context.MODE_PRIVATE)
        val dateKey = date.toString()
        val unchanged =
            preferences.getString(KEY_CACHE_DATE, null) == dateKey &&
                preferences.getString(KEY_CACHE_DAY_TYPE, null) == dayType.name &&
                preferences.getString(KEY_CACHE_FINGERPRINT, null) == fingerprint
        if (unchanged) return false

        preferences
            .edit()
            .putString(KEY_CACHE_DATE, dateKey)
            .putString(KEY_CACHE_DAY_TYPE, dayType.name)
            .putString(KEY_CACHE_FINGERPRINT, fingerprint)
            .apply()
        return true
    }

    private fun cachedDayType(
        context: Context,
        date: LocalDate,
    ): GreetingDayType? {
        val preferences = context.getSharedPreferences(CALENDAR_CACHE_PREFERENCES, Context.MODE_PRIVATE)
        if (preferences.getString(KEY_CACHE_DATE, null) != date.toString()) return null
        return preferences
            .getString(KEY_CACHE_DAY_TYPE, null)
            ?.let { runCatching { GreetingDayType.valueOf(it) }.getOrNull() }
    }

    private const val CALENDAR_CACHE_PREFERENCES = "startup_greeting_calendar_cache"
    private const val KEY_CACHE_DATE = "cache_date"
    private const val KEY_CACHE_DAY_TYPE = "cache_day_type"
    private const val KEY_CACHE_FINGERPRINT = "cache_event_fingerprint"

    private fun readCalendarEvents(
        context: Context,
        date: LocalDate,
    ): List<GreetingCalendarEvent> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return emptyList()
        }

        return runCatching {
            val eventRows = readAllDayEventRows(context, date)
            val calendarNames = readCalendarNames(context, eventRows.map { it.second }.distinct())
            eventRows.map { (title, calendarId) ->
                GreetingCalendarEvent(title, calendarNames[calendarId].orEmpty())
            }
        }.getOrDefault(emptyList())
    }

    private fun readAllDayEventRows(
        context: Context,
        date: LocalDate,
    ): List<Pair<String, Long>> {
        val startUtc = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val endUtc =
            date
                .plusDays(1)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        val projection =
            arrayOf(
                CalendarContract.Events.TITLE,
                CalendarContract.Events.CALENDAR_ID,
                CalendarContract.Events.ALL_DAY,
            )
        val selection =
            CalendarContract.Events.DTSTART + " < ? AND " +
                CalendarContract.Events.DTEND + " > ? AND " +
                CalendarContract.Events.ALL_DAY + " = 1"
        val rows = mutableListOf<Pair<String, Long>>()
        context.contentResolver
            .query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                selection,
                arrayOf(endUtc.toString(), startUtc.toString()),
                null,
            )?.use { cursor ->
                val titleIndex = cursor.getColumnIndexOrThrow(CalendarContract.Events.TITLE)
                val calendarIdIndex = cursor.getColumnIndexOrThrow(CalendarContract.Events.CALENDAR_ID)
                while (cursor.moveToNext()) {
                    rows += cursor.getString(titleIndex).orEmpty() to cursor.getLong(calendarIdIndex)
                }
            }
        return rows
    }

    private fun readCalendarNames(
        context: Context,
        calendarIds: List<Long>,
    ): Map<Long, String> {
        if (calendarIds.isEmpty()) return emptyMap()
        val projection =
            arrayOf(
                CalendarContract.Calendars._ID,
                CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            )
        val selection = CalendarContract.Calendars._ID + " IN (" + calendarIds.joinToString(",") + ")"
        return buildMap {
            context.contentResolver
                .query(
                    CalendarContract.Calendars.CONTENT_URI,
                    projection,
                    selection,
                    null,
                    null,
                )?.use { cursor ->
                    val idIndex = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
                    val nameIndex = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                    while (cursor.moveToNext()) {
                        put(cursor.getLong(idIndex), cursor.getString(nameIndex).orEmpty())
                    }
                }
        }
    }
}

internal enum class GreetingStyle {
    PROFESSIONAL,
    GENTLE,
    FEMININE,
    MASCULINE,
}

internal enum class GreetingDayType {
    WORKDAY,
    REST_DAY,
    HOLIDAY,
}

internal enum class GreetingTimeSegment {
    DAWN,
    MORNING,
    PREPARATION,
    MIDDAY,
    AFTERNOON,
    EVENING,
    LATE,
    ;

    companion object {
        fun fromHour(hour: Int): GreetingTimeSegment {
            require(hour in 0..23)
            return when (hour) {
                in 5..7 -> DAWN
                in 8..9 -> MORNING
                in 10..11 -> PREPARATION
                in 12..14 -> MIDDAY
                in 15..16 -> AFTERNOON
                in 17..20 -> EVENING
                else -> LATE
            }
        }
    }
}

internal data class GreetingCalendarEvent(
    val title: String,
    val calendarName: String,
)

internal data class GreetingOption(
    val id: String,
    val text: String,
)

internal fun classifyDay(
    date: LocalDate,
    events: List<GreetingCalendarEvent>,
): GreetingDayType {
    val descriptions =
        events.map {
            (it.title + " " + it.calendarName).lowercase(Locale.ROOT)
        }
    val workdayMarkers = listOf("调休上班", "补班", "工作日", "上班", "working day", "workday")
    val holidayMarkers =
        listOf(
            "节假日",
            "公共假期",
            "法定假日",
            "春节",
            "清明节",
            "劳动节",
            "端午节",
            "中秋节",
            "国庆节",
            "元旦",
            "holiday",
        )
    val restMarkers = listOf("休息日", "休假", "放假", "休班", "day off", "rest day")

    if (descriptions.any { text -> workdayMarkers.any(text::contains) }) {
        return GreetingDayType.WORKDAY
    }
    if (descriptions.any { text -> holidayMarkers.any(text::contains) }) {
        return GreetingDayType.HOLIDAY
    }
    if (descriptions.any { text -> restMarkers.any(text::contains) }) {
        return GreetingDayType.REST_DAY
    }
    return if (date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY) {
        GreetingDayType.REST_DAY
    } else {
        GreetingDayType.WORKDAY
    }
}

internal fun chooseOption(
    options: List<GreetingOption>,
    lastGreetingId: String?,
): GreetingOption {
    require(options.isNotEmpty())
    val candidates = options.filterNot { it.id == lastGreetingId }.ifEmpty { options }
    return candidates.random()
}

private fun optionsFor(
    dayType: GreetingDayType,
    segment: GreetingTimeSegment,
    style: GreetingStyle,
): List<GreetingOption> {
    // 目前提供专业风格；其他风格枚举与独立入口已预留，后续设置页接入各自文案池。
    val phrasePool =
        when (style) {
            GreetingStyle.PROFESSIONAL,
            GreetingStyle.GENTLE,
            GreetingStyle.FEMININE,
            GreetingStyle.MASCULINE,
            -> professionalPhrases[dayType]?.get(segment).orEmpty()
        }
    return phrasePool.mapIndexed { index, text ->
        GreetingOption(dayType.name + "_" + segment.name + "_" + index, text)
    }
}

private val professionalPhrases =
    mapOf(
        GreetingDayType.WORKDAY to
            mapOf(
                GreetingTimeSegment.DAWN to
                    listOf(
                        "新的一天，从有序准备开始。",
                        "厨房已就位，今天从容展开。",
                        "把准备做好，让工作自然开始。",
                    ),
                GreetingTimeSegment.MORNING to
                    listOf(
                        "今天的工作，准备就绪了吗？",
                        "让每一步准备，都有明确安排。",
                        "从容开工，专注每一份出品。",
                    ),
                GreetingTimeSegment.PREPARATION to
                    listOf(
                        "把握节奏，为午间出品做好准备。",
                        "准备到位，出品自然有序。",
                        "每一项细节，都值得认真对待。",
                    ),
                GreetingTimeSegment.MIDDAY to
                    listOf(
                        "保持节奏，让每一份出品稳定如一。",
                        "专注当下，把每一道工序做好。",
                        "忙而有序，才是厨房的节奏。",
                    ),
                GreetingTimeSegment.AFTERNOON to
                    listOf(
                        "稍作整理，为下一段工作留出余地。",
                        "补充与检查，让流程继续顺畅。",
                        "把细节理顺，接下来的工作更从容。",
                    ),
                GreetingTimeSegment.EVENING to
                    listOf(
                        "晚间工作即将展开，保持从容。",
                        "准备到位，迎接今晚的每一份出品。",
                        "让节奏稳定，让出品保持标准。",
                    ),
                GreetingTimeSegment.LATE to
                    listOf(
                        "收好今天的节奏，也为明天做好准备。",
                        "今天的工作，值得一次认真整理。",
                        "让收尾有序，让明天更从容。",
                    ),
            ),
        GreetingDayType.REST_DAY to
            mapOf(
                GreetingTimeSegment.DAWN to
                    listOf(
                        "清晨可以慢一些，按自己的节奏开始。",
                        "给今天留一点从容，也给自己一点余地。",
                        "新的一天，不妨从轻松开始。",
                    ),
                GreetingTimeSegment.MORNING to
                    listOf(
                        "今天的节奏，可以从容一些。",
                        "不赶时间，也别忘了照顾好自己。",
                        "把今天安排好，也给休息留些空间。",
                    ),
                GreetingTimeSegment.PREPARATION to
                    listOf(
                        "慢一点也没关系，准备依然可以有序。",
                        "给工作留出余地，也给自己留些时间。",
                        "从容安排，让今天保持轻松。",
                    ),
                GreetingTimeSegment.MIDDAY to
                    listOf(
                        "保持自己的节奏，事情一件件做好。",
                        "忙碌之外，也记得给自己一点时间。",
                        "今天不必匆忙，稳稳做好眼前的事。",
                    ),
                GreetingTimeSegment.AFTERNOON to
                    listOf(
                        "午后留白，也是安排的一部分。",
                        "整理好手边的事，再安心享受片刻。",
                        "让节奏慢下来，让思绪清晰一些。",
                    ),
                GreetingTimeSegment.EVENING to
                    listOf(
                        "今晚从容一点，给一天留个舒适的结尾。",
                        "让工作有序，也让休息真正开始。",
                        "把今天安排妥当，剩下的交给轻松。",
                    ),
                GreetingTimeSegment.LATE to
                    listOf(
                        "夜深了，愿今天有一个安稳的收尾。",
                        "把手边的事情收好，安心休息。",
                        "留一点宁静给自己，明天再继续。",
                    ),
            ),
        GreetingDayType.HOLIDAY to
            mapOf(
                GreetingTimeSegment.DAWN to
                    listOf(
                        "节日的清晨，也从容地开始。",
                        "新的一天，愿厨房与心情都井然有序。",
                        "把节日的准备，安排得恰到好处。",
                    ),
                GreetingTimeSegment.MORNING to
                    listOf(
                        "节日已至，今天也从容开场。",
                        "让每一份准备，都配得上这一天。",
                        "节日的工作，也可以有条不紊。",
                    ),
                GreetingTimeSegment.PREPARATION to
                    listOf(
                        "为节日时刻做好准备，让出品保持水准。",
                        "节日的节奏，更需要细致与从容。",
                        "准备充分，让每一份心意恰到好处。",
                    ),
                GreetingTimeSegment.MIDDAY to
                    listOf(
                        "节日忙碌之中，也保持稳定的节奏。",
                        "让每一份出品，都带着应有的用心。",
                        "专注眼前，把节日的每一刻做好。",
                    ),
                GreetingTimeSegment.AFTERNOON to
                    listOf(
                        "节日的午后，继续从容安排。",
                        "稍作整理，让接下来的时光更顺畅。",
                        "把细节照顾好，让节日保持美好。",
                    ),
                GreetingTimeSegment.EVENING to
                    listOf(
                        "今晚的每一份出品，都值得认真对待。",
                        "节日夜晚，愿一切准备恰到好处。",
                        "保持从容，让今晚的节奏恰如其分。",
                    ),
                GreetingTimeSegment.LATE to
                    listOf(
                        "节日将近尾声，把今天妥善收好。",
                        "为今天留下一个有序而温暖的结尾。",
                        "收好节日的忙碌，也留住今天的美好。",
                    ),
            ),
    )
