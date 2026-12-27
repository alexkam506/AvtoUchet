package ru.autouchet.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.autouchet.app.calendar.CalendarSync
import ru.autouchet.app.data.DayRecord
import ru.autouchet.app.data.RepairEntry
import ru.autouchet.app.data.RepairRepository
import ru.autouchet.app.data.ReportPeriod
import ru.autouchet.app.util.formatMoney
import java.time.LocalDate

class RepairViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = RepairRepository(app)

    private val _days = MutableStateFlow(repository.load())
    val days = _days.asStateFlow()

    private val _today = MutableStateFlow(LocalDate.now())
    val today = _today.asStateFlow()

    private val _selectedDate = MutableStateFlow(LocalDate.now())
    val selectedDate = _selectedDate.asStateFlow()

    private val _syncing = MutableStateFlow(false)
    val syncing = _syncing.asStateFlow()

    private val _reportPeriod = MutableStateFlow(repository.loadReportPeriod())
    val reportPeriod = _reportPeriod.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private val syncMutex = Mutex()

    /** Вызывается при возвращении в приложение: если наступил новый день — открываем его. */
    fun refreshToday() {
        val now = LocalDate.now()
        val previousToday = _today.value
        if (now != previousToday) {
            _today.value = now
            if (_selectedDate.value == previousToday) {
                _selectedDate.value = now
            }
        }
        syncOnResume()
    }

    fun selectDate(date: LocalDate) {
        if (!date.isAfter(_today.value)) {
            _selectedDate.value = date
        }
    }

    fun goToToday() {
        _selectedDate.value = _today.value
    }

    fun shiftDay(deltaDays: Long) {
        val next = _selectedDate.value.plusDays(deltaDays)
        if (!next.isAfter(_today.value)) {
            _selectedDate.value = next
        }
    }

    fun addEntry(date: LocalDate, car: String, plate: String, work: String, cost: Double) {
        val changed = mutateDay(date) { record ->
            record.copy(
                entries = record.entries + RepairEntry(
                    car = car.trim(),
                    plate = plate.trim().uppercase(),
                    work = work.trim(),
                    cost = cost
                )
            )
        }
        if (changed) autoSyncAfterChange(date)
    }

    fun updateEntry(date: LocalDate, entry: RepairEntry) {
        val changed = mutateDay(date) { record ->
            record.copy(
                entries = record.entries.map { current ->
                    if (current.id == entry.id) {
                        entry.copy(
                            car = entry.car.trim(),
                            plate = entry.plate.trim().uppercase(),
                            work = entry.work.trim()
                        )
                    } else {
                        current
                    }
                }
            )
        }
        if (changed) autoSyncAfterChange(date)
    }

    fun deleteEntry(date: LocalDate, entryId: String) {
        val changed = mutateDay(date) { record ->
            record.copy(entries = record.entries.filterNot { it.id == entryId })
        }
        if (changed) autoSyncAfterChange(date)
    }

    fun closeDay(date: LocalDate) {
        val record = _days.value[date] ?: return
        if (record.entries.isEmpty()) {
            notify("Нельзя закрыть день без записей")
            return
        }
        updateDay(date) {
            // Состав записей не меняется, поэтому updatedAt не трогаем — событие в календаре остаётся актуальным.
            it.copy(closedAt = System.currentTimeMillis())
        }
        notify("День закрыт. Итого: ${formatMoney(record.total)}")
    }

    fun reopenDay(date: LocalDate) {
        updateDay(date) {
            it.copy(closedAt = null)
        }
        notify("День снова открыт — можно вносить изменения")
    }

    fun selectReportPeriod(period: ReportPeriod) {
        if (_reportPeriod.value != period) {
            _reportPeriod.value = period
            repository.saveReportPeriod(period)
        }
    }

    fun syncToCalendar(date: LocalDate) {
        requestCalendarSync(date, silent = false)
    }

    /** Сохраняет итог дня в календарь. При silent = true работает без сообщений и спиннера. */
    private fun requestCalendarSync(date: LocalDate, silent: Boolean) {
        viewModelScope.launch {
            syncMutex.withLock {
                val record = _days.value[date] ?: DayRecord()
                if (record.entries.isEmpty()) {
                    if (!silent) notify("Нет записей для синхронизации с календарём")
                    return@withLock
                }
                if (!CalendarSync.hasPermission(getApplication())) {
                    if (!silent) notify("Без доступа к календарю синхронизация невозможна")
                    return@withLock
                }
                if (silent && record.isSynced && !record.needsCalendarSync) return@withLock
                if (!silent) _syncing.value = true
                try {
                    val result = withContext(Dispatchers.IO) {
                        runCatching { CalendarSync.syncDay(getApplication(), date, record) }
                    }
                    result.onSuccess { eventId ->
                        val syncedAt = System.currentTimeMillis()
                        updateDay(date) { current ->
                            if (current.updatedAt > record.updatedAt) {
                                // Записи успели измениться во время синхронизации — потребуется ещё одно обновление.
                                current.copy(calendarEventId = eventId)
                            } else {
                                current.copy(
                                    calendarEventId = eventId,
                                    calendarSyncedAt = syncedAt
                                )
                            }
                        }
                        if (!silent) notify("День сохранён в календаре: ${formatMoney(record.total)}")
                    }.onFailure { error ->
                        if (!silent) {
                            notify("Не удалось сохранить в календарь: ${error.message ?: "ошибка"}")
                        }
                    }
                } finally {
                    if (!silent) _syncing.value = false
                }
            }
        }
    }

    /**
     * Автоматически сохраняет итог дня в календарь после изменения записей
     * (если доступ к календарю уже выдан). Если записей не осталось — удаляет событие.
     */
    private fun autoSyncAfterChange(date: LocalDate) {
        val record = _days.value[date] ?: return
        if (!CalendarSync.hasPermission(getApplication())) return
        if (record.entries.isEmpty()) {
            val eventId = record.calendarEventId ?: return
            removeFromCalendar(date, eventId)
        } else {
            requestCalendarSync(date, silent = true)
        }
    }

    private fun removeFromCalendar(date: LocalDate, eventId: Long) {
        viewModelScope.launch {
            syncMutex.withLock {
                withContext(Dispatchers.IO) {
                    runCatching { CalendarSync.deleteEvent(getApplication(), eventId) }
                }
                val newDays = _days.value.toMutableMap()
                val current = newDays[date] ?: return@withLock
                val cleared = current.copy(calendarEventId = null, calendarSyncedAt = null)
                if (cleared.entries.isEmpty() && cleared.closedAt == null) {
                    newDays.remove(date)
                } else {
                    newDays[date] = cleared
                }
                _days.value = newDays
                repository.save(newDays)
            }
        }
    }

    /**
     * При возвращении в приложение убирает напоминания у событий приложения
     * и досинхронизирует изменившиеся дни.
     */
    private fun syncOnResume() {
        if (!CalendarSync.hasPermission(getApplication())) return
        val snapshot = _days.value
        val eventIds = snapshot.values.mapNotNull { it.calendarEventId }
        val today = _today.value
        val outdated = snapshot.filter { (date, record) ->
            record.entries.isNotEmpty() && (
                record.needsCalendarSync ||
                    (date == today && !record.isSynced)
                )
        }.keys.toList()
        if (eventIds.isEmpty() && outdated.isEmpty()) return
        viewModelScope.launch {
            syncMutex.withLock {
                if (eventIds.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        runCatching { CalendarSync.clearReminders(getApplication(), eventIds) }
                    }
                }
            }
            outdated.forEach { date -> requestCalendarSync(date, silent = true) }
        }
    }

    fun notify(text: String) {
        _messages.tryEmit(text)
    }

    private fun mutateDay(date: LocalDate, transform: (DayRecord) -> DayRecord): Boolean {
        val current = _days.value[date] ?: DayRecord()
        if (current.isClosed) {
            notify("День закрыт. Откройте его, чтобы вносить изменения")
            return false
        }
        val updated = transform(current).copy(updatedAt = System.currentTimeMillis())
        val newDays = _days.value.toMutableMap()
        if (updated.entries.isEmpty() && updated.closedAt == null && updated.calendarSyncedAt == null) {
            newDays.remove(date)
        } else {
            newDays[date] = updated
        }
        _days.value = newDays
        repository.save(newDays)
        return true
    }

    private fun updateDay(date: LocalDate, transform: (DayRecord) -> DayRecord) {
        val newDays = _days.value.toMutableMap()
        newDays[date] = transform(newDays[date] ?: DayRecord())
        _days.value = newDays
        repository.save(newDays)
    }
}
