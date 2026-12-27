package ru.autouchet.app.data

/** Период отчёта. Выбранный пользователем период запоминается для следующих открытий. */
enum class ReportPeriod(val key: String) {
    WEEK("week"),
    TWO_WEEKS("two_weeks"),
    MONTH("month");

    companion object {
        val DEFAULT = WEEK

        fun fromKey(key: String?): ReportPeriod =
            entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}
