package ru.autouchet.app.calendar

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import ru.autouchet.app.data.DayRecord
import ru.autouchet.app.util.formatMoney
import ru.autouchet.app.util.pluralCars
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone

/**
 * Синхронизация дня с системным календарём: создаёт (или обновляет) событие
 * на весь день с итоговой суммой и списком автомобилей.
 */
object CalendarSync {

    private val PERMISSIONS = arrayOf(
        Manifest.permission.READ_CALENDAR,
        Manifest.permission.WRITE_CALENDAR
    )

    private const val LOCAL_ACCOUNT_NAME = "АвтоУчёт"

    fun hasPermission(context: Context): Boolean = PERMISSIONS.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    fun requiredPermissions(): Array<String> = PERMISSIONS

    /**
     * Создаёт или обновляет событие в календаре и возвращает его id.
     * Бросает исключение, если календарь недоступен.
     */
    fun syncDay(context: Context, date: LocalDate, record: DayRecord): Long {
        val resolver = context.contentResolver
        val calendarId = findWritableCalendar(context) ?: createLocalCalendar(context)

        val startMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val endMillis = date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

        val count = record.entries.size
        val title = "Ремонт авто: $count ${pluralCars(count)} · ${formatMoney(record.total)}"
        val description = record.entries.joinToString("\n") { entry ->
            val plate = if (entry.plate.isNotBlank()) " (${entry.plate})" else ""
            val work = if (entry.work.isNotBlank()) " — ${entry.work.replace("\n", ", ")}" else ""
            "• ${entry.car}$plate$work — ${formatMoney(entry.cost)}"
        } + "\n\nИтого за день: ${formatMoney(record.total)}"

        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DESCRIPTION, description)
            put(CalendarContract.Events.ALL_DAY, 1)
            // Для событий «на весь день» провайдер требует часовой пояс UTC.
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getTimeZone("UTC").id)
            put(CalendarContract.Events.DTSTART, startMillis)
            put(CalendarContract.Events.DTEND, endMillis)
            put(CalendarContract.Events.HAS_ALARM, 0)
        }

        val existingId = record.calendarEventId
        if (existingId != null) {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existingId)
            // Календарь события при обновлении менять нельзя.
            val updateValues = ContentValues(values).apply {
                remove(CalendarContract.Events.CALENDAR_ID)
            }
            val updated = runCatching { resolver.update(uri, updateValues, null, null) }.getOrDefault(0)
            if (updated > 0) {
                ensureNoReminders(resolver, existingId)
                return existingId
            }
        }

        val inserted = resolver.insert(CalendarContract.Events.CONTENT_URI, values)
            ?: throw IllegalStateException("календарь недоступен")
        val eventId = ContentUris.parseId(inserted)
        ensureNoReminders(resolver, eventId)
        return eventId
    }

    /**
     * Убирает напоминания у событий приложения: некоторые календари и сервисы
     * синхронизации могут добавлять их автоматически, даже если событие создано без них.
     */
    fun clearReminders(context: Context, eventIds: Collection<Long>) {
        if (eventIds.isEmpty()) return
        val resolver = context.contentResolver
        eventIds.forEach { eventId ->
            runCatching { ensureNoReminders(resolver, eventId) }
        }
    }

    /** Удаляет событие из календаря (например, если все записи дня удалены). */
    fun deleteEvent(context: Context, eventId: Long): Boolean {
        val resolver = context.contentResolver
        return runCatching {
            runCatching {
                resolver.delete(
                    CalendarContract.Reminders.CONTENT_URI,
                    "${CalendarContract.Reminders.EVENT_ID}=?",
                    arrayOf(eventId.toString())
                )
            }
            resolver.delete(
                ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
                null,
                null
            ) > 0
        }.getOrDefault(false)
    }

    /** Гарантирует, что у события нет напоминаний и флаг hasAlarm сброшен. */
    private fun ensureNoReminders(resolver: ContentResolver, eventId: Long) {
        runCatching {
            resolver.delete(
                CalendarContract.Reminders.CONTENT_URI,
                "${CalendarContract.Reminders.EVENT_ID}=?",
                arrayOf(eventId.toString())
            )
        }
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
        val hasAlarm = runCatching {
            resolver.query(
                uri, arrayOf(CalendarContract.Events.HAS_ALARM), null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            } ?: 0
        }.getOrDefault(0)
        if (hasAlarm != 0) {
            runCatching {
                val values = ContentValues().apply {
                    put(CalendarContract.Events.HAS_ALARM, 0)
                }
                resolver.update(uri, values, null, null)
            }
        }
    }

    /** Открывает системный календарь на выбранной дате. */
    fun openCalendarAt(context: Context, date: LocalDate): Boolean {
        val millis = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val uri = CalendarContract.CONTENT_URI.buildUpon()
            .appendPath("time")
            .appendQueryParameter("DATE", millis.toString())
            .build()
        return runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
    }

    private fun findWritableCalendar(context: Context): Long? {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.IS_PRIMARY
        )
        val selection = "${CalendarContract.Calendars.VISIBLE}=1 AND " +
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL}>=?"
        val args = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())

        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI, projection, selection, args, null
        )?.use { cursor ->
            var bestId: Long? = null
            var bestScore = -1
            val primaryIndex = cursor.getColumnIndex(CalendarContract.Calendars.IS_PRIMARY)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val access = cursor.getInt(1)
                val primary = if (primaryIndex >= 0) cursor.getInt(primaryIndex) else 0
                val score = (if (primary == 1) 100 else 0) +
                    (if (access >= CalendarContract.Calendars.CAL_ACCESS_OWNER) 10 else 0) +
                    (if (access >= CalendarContract.Calendars.CAL_ACCESS_EDITOR) 5 else 0)
                if (score > bestScore) {
                    bestScore = score
                    bestId = id
                }
            }
            if (bestId != null) return bestId
        }
        return null
    }

    /** Если на устройстве нет доступного календаря, создаём локальный «АвтоУчёт». */
    private fun createLocalCalendar(context: Context): Long {
        val resolver = context.contentResolver
        val uri = CalendarContract.Calendars.CONTENT_URI.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT_NAME)
            .appendQueryParameter(
                CalendarContract.Calendars.ACCOUNT_TYPE,
                CalendarContract.ACCOUNT_TYPE_LOCAL
            )
            .build()

        val values = ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT_NAME)
            put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(CalendarContract.Calendars.NAME, LOCAL_ACCOUNT_NAME)
            put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, LOCAL_ACCOUNT_NAME)
            put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFF0B57D0.toInt())
            put(
                CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
                CalendarContract.Calendars.CAL_ACCESS_OWNER
            )
            put(CalendarContract.Calendars.OWNER_ACCOUNT, LOCAL_ACCOUNT_NAME)
            put(CalendarContract.Calendars.VISIBLE, 1)
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
            put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, TimeZone.getDefault().id)
        }

        val created = resolver.insert(uri, values)
            ?: throw IllegalStateException("не удалось создать календарь")
        return ContentUris.parseId(created)
    }
}
