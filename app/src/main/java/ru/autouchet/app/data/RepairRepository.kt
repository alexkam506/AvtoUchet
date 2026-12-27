package ru.autouchet.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Хранилище дней в SharedPreferences (JSON). */
class RepairRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): Map<LocalDate, DayRecord> {
        val raw = prefs.getString(KEY_DAYS, null) ?: return emptyMap()
        return runCatching { parse(raw) }.getOrDefault(emptyMap())
    }

    fun save(days: Map<LocalDate, DayRecord>) {
        prefs.edit().putString(KEY_DAYS, serialize(days)).apply()
    }

    fun loadReportPeriod(): ReportPeriod =
        ReportPeriod.fromKey(prefs.getString(KEY_REPORT_PERIOD, null))

    fun saveReportPeriod(period: ReportPeriod) {
        prefs.edit().putString(KEY_REPORT_PERIOD, period.key).apply()
    }

    private fun parse(raw: String): Map<LocalDate, DayRecord> {
        val root = JSONObject(raw)
        val result = mutableMapOf<LocalDate, DayRecord>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val date = runCatching { LocalDate.parse(key) }.getOrNull() ?: continue
            val obj = root.optJSONObject(key) ?: continue
            result[date] = parseDay(obj)
        }
        return result
    }

    private fun parseDay(obj: JSONObject): DayRecord {
        val entries = mutableListOf<RepairEntry>()
        val array = obj.optJSONArray("entries") ?: JSONArray()
        for (i in 0 until array.length()) {
            val e = array.optJSONObject(i) ?: continue
            entries += RepairEntry(
                id = e.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                car = e.optString("car"),
                plate = e.optString("plate"),
                work = e.optString("work"),
                cost = e.optDouble("cost", 0.0).let { if (it.isNaN()) 0.0 else it },
                createdAt = e.optLong("createdAt", 0L)
            )
        }
        return DayRecord(
            entries = entries,
            closedAt = obj.optLongOrNull("closedAt"),
            calendarEventId = obj.optLongOrNull("calendarEventId"),
            calendarSyncedAt = obj.optLongOrNull("calendarSyncedAt"),
            updatedAt = obj.optLong("updatedAt", 0L)
        )
    }

    private fun serialize(days: Map<LocalDate, DayRecord>): String {
        val root = JSONObject()
        days.forEach { (date, day) ->
            val obj = JSONObject()
            val entries = JSONArray()
            day.entries.forEach { e ->
                entries.put(
                    JSONObject()
                        .put("id", e.id)
                        .put("car", e.car)
                        .put("plate", e.plate)
                        .put("work", e.work)
                        .put("cost", e.cost)
                        .put("createdAt", e.createdAt)
                )
            }
            obj.put("entries", entries)
            day.closedAt?.let { obj.put("closedAt", it) }
            day.calendarEventId?.let { obj.put("calendarEventId", it) }
            day.calendarSyncedAt?.let { obj.put("calendarSyncedAt", it) }
            obj.put("updatedAt", day.updatedAt)
            root.put(date.toString(), obj)
        }
        return root.toString()
    }

    private fun JSONObject.optLongOrNull(name: String): Long? =
        if (has(name) && !isNull(name)) optLong(name) else null

    private companion object {
        const val PREFS_NAME = "autouchet_store"
        const val KEY_DAYS = "days_json"
        const val KEY_REPORT_PERIOD = "report_period"
    }
}
