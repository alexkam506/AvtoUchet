package ru.autouchet.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.autouchet.app.RepairViewModel
import ru.autouchet.app.calendar.CalendarSync
import java.time.LocalDate

@Composable
fun AvtoUchetApp(
    viewModel: RepairViewModel,
    snackbarHostState: SnackbarHostState
) {
    val days by viewModel.days.collectAsStateWithLifecycle()
    val selectedDate by viewModel.selectedDate.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    val syncing by viewModel.syncing.collectAsStateWithLifecycle()

    val context = LocalContext.current

    var showReport by rememberSaveable { mutableStateOf(false) }
    var reportEndEpochDay by rememberSaveable { mutableLongStateOf(-1L) }
    var reportPeriodDays by rememberSaveable { mutableIntStateOf(7) }
    var pendingCalendarDate by remember { mutableStateOf<LocalDate?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val date = pendingCalendarDate
        pendingCalendarDate = null
        if (date != null) {
            if (CalendarSync.hasPermission(context)) {
                viewModel.syncToCalendar(date)
            } else {
                viewModel.notify("Без доступа к календарю синхронизация невозможна")
            }
        }
    }

    val requestSync: (LocalDate) -> Unit = { date ->
        if (CalendarSync.hasPermission(context)) {
            viewModel.syncToCalendar(date)
        } else {
            pendingCalendarDate = date
            permissionLauncher.launch(CalendarSync.requiredPermissions())
        }
    }

    if (showReport) {
        val endDate = if (reportEndEpochDay < 0L) today else LocalDate.ofEpochDay(reportEndEpochDay)
        ReportScreen(
            days = days,
            endDate = endDate,
            today = today,
            periodDays = reportPeriodDays,
            snackbarHostState = snackbarHostState,
            onPeriodChange = { reportPeriodDays = it },
            onShiftWindow = { delta ->
                val next = endDate.plusDays(delta)
                reportEndEpochDay = (if (next.isAfter(today)) today else next).toEpochDay()
            },
            onBack = { showReport = false },
            onOpenDay = { date ->
                viewModel.selectDate(date)
                showReport = false
            }
        )
    } else {
        MainScreen(
            days = days,
            selectedDate = selectedDate,
            today = today,
            syncing = syncing,
            snackbarHostState = snackbarHostState,
            onSelectDate = viewModel::selectDate,
            onShiftDay = viewModel::shiftDay,
            onToday = viewModel::goToToday,
            onAddEntry = viewModel::addEntry,
            onUpdateEntry = viewModel::updateEntry,
            onDeleteEntry = viewModel::deleteEntry,
            onCloseDay = viewModel::closeDay,
            onReopenDay = viewModel::reopenDay,
            onRequestSync = requestSync,
            onOpenInCalendar = { date ->
                if (!CalendarSync.openCalendarAt(context, date)) {
                    viewModel.notify("На устройстве не найдено приложение календаря")
                }
            },
            onOpenReport = {
                reportEndEpochDay = selectedDate.toEpochDay()
                showReport = true
            }
        )
    }
}
