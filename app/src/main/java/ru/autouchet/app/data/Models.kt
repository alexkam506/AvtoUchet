package ru.autouchet.app.data

import java.util.UUID

/** Одна строка списка выполненных работ с ценой этой работы. */
data class WorkLine(
    val title: String = "",
    val price: Double = 0.0
)

/** Одна запись о выполненном ремонте автомобиля. */
data class RepairEntry(
    val id: String = UUID.randomUUID().toString(),
    val car: String,
    val plate: String = "",
    val work: String = "",
    val cost: Double,
    val createdAt: Long = System.currentTimeMillis(),
    val workLines: List<WorkLine> = emptyList()
)

/** Всё, что относится к одному календарному дню. */
data class DayRecord(
    val entries: List<RepairEntry> = emptyList(),
    val closedAt: Long? = null,
    val calendarEventId: Long? = null,
    val calendarSyncedAt: Long? = null,
    val updatedAt: Long = 0L
) {
    val total: Double get() = entries.sumOf { it.cost }
    val isClosed: Boolean get() = closedAt != null
    val isSynced: Boolean get() = calendarSyncedAt != null
    val needsCalendarSync: Boolean get() = calendarSyncedAt != null && updatedAt > calendarSyncedAt
}
