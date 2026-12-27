package ru.autouchet.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LooksOne
import androidx.compose.material.icons.filled.LooksTwo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.autouchet.app.data.ReportPeriod

/** Короткое название периода для переключателя внутри отчёта. */
internal fun periodShortTitle(period: ReportPeriod): String = when (period) {
    ReportPeriod.WEEK -> "Неделя"
    ReportPeriod.TWO_WEEKS -> "2 недели"
    ReportPeriod.MONTH -> "Месяц"
}

/** Название варианта в окне выбора отчёта. */
internal fun periodDialogTitle(period: ReportPeriod): String = when (period) {
    ReportPeriod.WEEK -> "1 неделя"
    ReportPeriod.TWO_WEEKS -> "2 недели"
    ReportPeriod.MONTH -> "Месяц"
}

internal fun periodDialogSubtitle(period: ReportPeriod): String = when (period) {
    ReportPeriod.WEEK -> "Последние 7 дней"
    ReportPeriod.TWO_WEEKS -> "Последние 14 дней"
    ReportPeriod.MONTH -> "Календарный месяц — с 1-го числа"
}

private fun periodIcon(period: ReportPeriod): ImageVector = when (period) {
    ReportPeriod.WEEK -> Icons.Default.LooksOne
    ReportPeriod.TWO_WEEKS -> Icons.Default.LooksTwo
    ReportPeriod.MONTH -> Icons.Default.CalendarMonth
}

/**
 * Небольшое окно выбора периода отчёта.
 * Последний выбранный вариант отмечается галочкой и показывается первым, чтобы открыть его одним касанием.
 */
@Composable
fun ReportPeriodDialog(
    selected: ReportPeriod,
    onSelect: (ReportPeriod) -> Unit,
    onDismiss: () -> Unit
) {
    val ordered = remember(selected) {
        listOf(selected) + ReportPeriod.entries.filter { it != selected }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Какой отчёт открыть?",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ordered.forEach { period ->
                    val isSelected = period == selected
                    Surface(
                        onClick = { onSelect(period) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = periodIcon(period),
                                contentDescription = null,
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = periodDialogTitle(period),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = periodDialogSubtitle(period),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Выбрано в прошлый раз",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}
