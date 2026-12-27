package ru.autouchet.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.autouchet.app.data.DayRecord
import ru.autouchet.app.data.ReportPeriod
import ru.autouchet.app.util.formatDayTitle
import ru.autouchet.app.util.formatMoney
import ru.autouchet.app.util.formatMoneyCompact
import ru.autouchet.app.util.formatPeriod
import ru.autouchet.app.util.formatWeekdayShort
import ru.autouchet.app.util.pluralCars
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Рассчитанное окно отчёта: какие дни показываем и как подписываем. */
internal data class ReportWindow(
    val startDate: LocalDate,
    val endDate: LocalDate,
    val dates: List<LocalDate>,
    val canGoForward: Boolean,
    val title: String,
    val totalTitle: String,
    val subtitle: String
)

/** Сдвиг окна отчёта стрелками: на неделю, две недели или один календарный месяц. */
internal fun shiftReportAnchor(anchor: LocalDate, period: ReportPeriod, direction: Int): LocalDate =
    when (period) {
        ReportPeriod.WEEK -> anchor.plusDays(7L * direction)
        ReportPeriod.TWO_WEEKS -> anchor.plusDays(14L * direction)
        ReportPeriod.MONTH -> anchor.plusMonths(direction.toLong())
    }

/**
 * Строит окно отчёта:
 * - неделя — последние 7 дней по [anchor];
 * - 2 недели — последние 14 дней по [anchor];
 * - месяц — календарный месяц, в котором находится [anchor] (для текущего месяца — по сегодняшний день).
 */
internal fun buildReportWindow(period: ReportPeriod, anchor: LocalDate, today: LocalDate): ReportWindow {
    val safeAnchor = if (anchor.isAfter(today)) today else anchor
    return when (period) {
        ReportPeriod.WEEK -> trailingWindow(safeAnchor, 7, "Отчёт за неделю", today)
        ReportPeriod.TWO_WEEKS -> trailingWindow(safeAnchor, 14, "Отчёт за 2 недели", today)
        ReportPeriod.MONTH -> {
            val month = YearMonth.from(safeAnchor)
            val first = month.atDay(1)
            val lastDay = month.atEndOfMonth()
            val end = if (lastDay.isAfter(today)) today else lastDay
            val dayCount = ChronoUnit.DAYS.between(first, end).toInt().coerceAtLeast(0)
            val dates = (0..dayCount).map { first.plusDays(it.toLong()) }
            ReportWindow(
                startDate = first,
                endDate = end,
                dates = dates,
                canGoForward = month.isBefore(YearMonth.from(today)),
                title = "Отчёт за месяц",
                totalTitle = "Итого за месяц",
                subtitle = "Календарный месяц"
            )
        }
    }
}

private fun trailingWindow(anchor: LocalDate, days: Int, title: String, today: LocalDate): ReportWindow {
    val end = anchor
    val start = end.minusDays((days - 1).toLong())
    return ReportWindow(
        startDate = start,
        endDate = end,
        dates = (0L until days.toLong()).map { start.plusDays(it) },
        canGoForward = end.isBefore(today),
        title = title,
        totalTitle = "Итого за $days дней",
        subtitle = if (end == today) "Последние $days дней" else "$days дней"
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(
    days: Map<LocalDate, DayRecord>,
    anchorDate: LocalDate,
    today: LocalDate,
    period: ReportPeriod,
    snackbarHostState: SnackbarHostState,
    onPeriodChange: (ReportPeriod) -> Unit,
    onShift: (Int) -> Unit,
    onBack: () -> Unit,
    onOpenDay: (LocalDate) -> Unit
) {
    BackHandler(onBack = onBack)

    val window = remember(period, anchorDate, today) { buildReportWindow(period, anchorDate, today) }
    val dateList = window.dates
    val records = dateList.map { days[it] ?: DayRecord() }
    val totals = records.map { it.total }
    val grandTotal = totals.sum()
    val totalCars = records.sumOf { it.entries.size }
    val openDays = records.count { it.entries.isNotEmpty() && !it.isClosed }
    val avgPerDay = if (dateList.isNotEmpty()) grandTotal / dateList.size else 0.0
    val avgCheck = if (totalCars > 0) grandTotal / totalCars else 0.0

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = window.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = formatPeriod(window.startDate, window.endDate),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "period") {
                PeriodSwitcher(
                    window = window,
                    period = period,
                    onPeriodChange = onPeriodChange,
                    onShift = onShift
                )
            }
            item(key = "total") {
                ReportTotalCard(
                    grandTotal = grandTotal,
                    totalCars = totalCars,
                    avgPerDay = avgPerDay,
                    avgCheck = avgCheck,
                    openDays = openDays,
                    totalTitle = window.totalTitle
                )
            }
            item(key = "chart") {
                ReportChartCard(
                    dateList = dateList,
                    totals = totals,
                    today = today,
                    onOpenDay = onOpenDay
                )
            }
            item(key = "details") {
                Text(
                    text = "Детализация по дням",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }
            items(dateList.reversed(), key = { it.toEpochDay() }) { date ->
                DayReportCard(
                    date = date,
                    record = days[date] ?: DayRecord(),
                    today = today,
                    onClick = { onOpenDay(date) }
                )
            }
        }
    }
}

@Composable
private fun PeriodSwitcher(
    window: ReportWindow,
    period: ReportPeriod,
    onPeriodChange: (ReportPeriod) -> Unit,
    onShift: (Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReportPeriod.entries.forEach { option ->
                    PeriodChip(
                        text = periodShortTitle(option),
                        selected = option == period,
                        onClick = { onPeriodChange(option) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onShift(-1) }) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Предыдущий период"
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = formatPeriod(window.startDate, window.endDate),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = window.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { onShift(1) }, enabled = window.canGoForward) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Следующий период",
                        tint = if (window.canGoForward) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PeriodChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun ReportTotalCard(
    grandTotal: Double,
    totalCars: Int,
    avgPerDay: Double,
    avgCheck: Double,
    openDays: Int,
    totalTitle: String
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Text(
                text = totalTitle,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = formatMoney(grandTotal),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            if (openDays > 0) {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Не закрыто дней: $openDays",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(
                    label = "Автомобилей",
                    value = totalCars.toString(),
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = "В среднем за день",
                    value = formatMoney(avgPerDay),
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = "Средний чек",
                    value = formatMoney(avgCheck),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                softWrap = false
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                maxLines = 2
            )
        }
    }
}

@Composable
private fun ReportChartCard(
    dateList: List<LocalDate>,
    totals: List<Double>,
    today: LocalDate,
    onOpenDay: (LocalDate) -> Unit
) {
    val maxTotal = totals.maxOrNull() ?: 0.0
    val count = dateList.size
    val spacing = 4.dp
    val chartScroll = rememberScrollState()
    LaunchedEffect(dateList.firstOrNull(), dateList.lastOrNull()) {
        // Длинный график открываем сразу на конце периода (сегодня), а не на его начале.
        chartScroll.scrollTo(Int.MAX_VALUE)
    }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Сумма по дням",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (count > 7) {
                    Text(
                        text = "листайте вбок ↔",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columnWidth = maxOf(44.dp, (maxWidth - spacing * (count - 1)) / count)
                Row(
                    modifier = Modifier.horizontalScroll(chartScroll),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                    verticalAlignment = Alignment.Bottom
                ) {
                    dateList.forEachIndexed { index, date ->
                        val total = totals[index]
                        val fraction = if (maxTotal > 0.0) (total / maxTotal).toFloat() else 0f
                        val barHeight = if (total <= 0.0) 3.dp else (108.dp * fraction).coerceAtLeast(8.dp)
                        val barColor = when {
                            total <= 0.0 -> MaterialTheme.colorScheme.outlineVariant
                            date == today -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.primary
                        }
                        val isToday = date == today
                        Column(
                            modifier = Modifier
                                .width(columnWidth)
                                .height(184.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            Text(
                                text = formatMoneyCompact(total),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .width(28.dp)
                                    .height(barHeight)
                                    .clip(
                                        RoundedCornerShape(
                                            topStart = 8.dp,
                                            topEnd = 8.dp,
                                            bottomStart = 2.dp,
                                            bottomEnd = 2.dp
                                        )
                                    )
                                    .background(barColor)
                                    .clickable { onOpenDay(date) }
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = formatWeekdayShort(date),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                            Text(
                                text = date.dayOfMonth.toString(),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayReportCard(
    date: LocalDate,
    record: DayRecord,
    today: LocalDate,
    onClick: () -> Unit
) {
    val hasEntries = record.entries.isNotEmpty()
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = formatDayTitle(date),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (date == today) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "сегодня",
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = daySubtitle(record),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = formatMoney(record.total),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (hasEntries) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .size(20.dp)
                )
            }
            if (hasEntries) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    record.entries.forEach { entry ->
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = buildString {
                                        append(entry.car)
                                        if (entry.plate.isNotBlank()) append(" · ${entry.plate}")
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                if (entry.work.isNotBlank()) {
                                    Text(
                                        text = entry.work,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = formatMoney(entry.cost),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun daySubtitle(record: DayRecord): String {
    if (record.entries.isEmpty()) return "Нет записей"
    val count = record.entries.size
    val base = "$count ${pluralCars(count)}"
    return if (record.isClosed) "$base · день закрыт" else "$base · день открыт"
}
