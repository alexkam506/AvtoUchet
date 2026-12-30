package ru.autouchet.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import ru.autouchet.app.data.WorkLine
import ru.autouchet.app.update.AppUpdater
import ru.autouchet.app.update.InstallResult
import ru.autouchet.app.update.UpdateCheckResult
import ru.autouchet.app.update.UpdateException
import ru.autouchet.app.update.UpdateInfo
import ru.autouchet.app.update.UpdateState
import ru.autouchet.app.util.WorkList
import ru.autouchet.app.util.formatMoney
import java.io.File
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

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState = _updateState.asStateFlow()
    private var updateJob: Job? = null
    private val currentVersion: String by lazy { AppUpdater.currentVersion(app) }

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private val syncMutex = Mutex()

    init {
        // После успешного обновления старый APK больше не нужен.
        viewModelScope.launch(Dispatchers.IO) {
            AppUpdater.cleanupOldUpdates(getApplication())
        }
    }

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
        refreshInstallPermission()
    }

    /** Проверяет на GitHub, есть ли версия новее установленной. */
    fun checkForUpdates() {
        val state = _updateState.value
        if (state is UpdateState.Checking || state is UpdateState.Downloading) return
        updateJob?.cancel()
        updateJob = viewModelScope.launch {
            _updateState.value = UpdateState.Checking
            val result = AppUpdater.checkForUpdates(currentVersion)
            if (_updateState.value !is UpdateState.Checking) return@launch
            _updateState.value = when (result) {
                is UpdateCheckResult.UpToDate -> UpdateState.UpToDate(result.latestVersion)
                is UpdateCheckResult.Available -> UpdateState.Available(result.info)
                is UpdateCheckResult.Error -> UpdateState.Failed(result.message)
            }
        }
    }

    /** Загружает APK доступного обновления во временную папку приложения. */
    fun downloadUpdate() {
        val available = _updateState.value as? UpdateState.Available ?: return
        val info = available.info
        updateJob?.cancel()
        updateJob = viewModelScope.launch {
            _updateState.value = UpdateState.Downloading(info, 0)
            try {
                val file = AppUpdater.downloadApk(getApplication(), info) { percent ->
                    val current = _updateState.value
                    if (current is UpdateState.Downloading && current.info == info) {
                        _updateState.value = current.copy(progress = percent)
                    }
                }
                if (_updateState.value is UpdateState.Downloading) {
                    _updateState.value = UpdateState.ReadyToInstall(info, file)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: UpdateException) {
                failDownloadIfActive(info, e.message ?: "Не удалось загрузить обновление. Попробуйте ещё раз.")
            } catch (e: Exception) {
                failDownloadIfActive(info, "Не удалось загрузить обновление. Попробуйте ещё раз.")
            }
        }
    }

    private fun failDownloadIfActive(info: UpdateInfo, message: String) {
        val current = _updateState.value
        if (current is UpdateState.Downloading && current.info == info) {
            _updateState.value = UpdateState.Failed(message)
        }
    }

    /** Открывает системный установщик; при необходимости сначала ведёт в настройки разрешения. */
    fun installDownloadedUpdate() {
        val current = _updateState.value
        val info: UpdateInfo
        val file: File
        when (current) {
            is UpdateState.ReadyToInstall -> {
                info = current.info
                file = current.file
            }
            is UpdateState.NeedsInstallPermission -> {
                info = current.info
                file = current.file
            }
            else -> return
        }
        when (val result = AppUpdater.installApk(getApplication(), file)) {
            InstallResult.Started -> Unit
            InstallResult.NeedsPermission -> {
                _updateState.value = UpdateState.NeedsInstallPermission(info, file)
                notify("Разрешите установку приложений из этого источника")
            }
            is InstallResult.Failed -> {
                _updateState.value = UpdateState.Failed(result.message)
            }
        }
    }

    /** После возвращения из настроек проверяет, выдано ли разрешение на установку. */
    fun refreshInstallPermission() {
        val current = _updateState.value
        if (current is UpdateState.NeedsInstallPermission &&
            AppUpdater.canInstallPackages(getApplication())
        ) {
            _updateState.value = UpdateState.ReadyToInstall(current.info, current.file)
        }
    }

    /** Закрывает окно обновления, отменяет текущую проверку или загрузку. */
    fun resetUpdateState() {
        updateJob?.cancel()
        updateJob = null
        _updateState.value = UpdateState.Idle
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

    fun addEntry(date: LocalDate, car: String, plate: String, workLines: List<WorkLine>) {
        val lines = WorkList.normalizeLines(workLines)
        val changed = mutateDay(date) { record ->
            record.copy(
                entries = record.entries + RepairEntry(
                    car = car.trim(),
                    plate = plate.trim().uppercase(),
                    work = WorkList.buildText(lines.map { it.title }),
                    cost = WorkList.totalCost(lines),
                    workLines = lines
                )
            )
        }
        if (changed) autoSyncAfterChange(date)
    }

    fun updateEntry(date: LocalDate, entry: RepairEntry) {
        val lines = WorkList.normalizeLines(entry.workLines)
        val changed = mutateDay(date) { record ->
            record.copy(
                entries = record.entries.map { current ->
                    if (current.id == entry.id) {
                        entry.copy(
                            car = entry.car.trim(),
                            plate = entry.plate.trim().uppercase(),
                            work = WorkList.buildText(lines.map { it.title }),
                            cost = WorkList.totalCost(lines),
                            workLines = lines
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
