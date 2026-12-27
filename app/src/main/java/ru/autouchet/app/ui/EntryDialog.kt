package ru.autouchet.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.autouchet.app.data.RepairEntry
import ru.autouchet.app.util.WorkList
import ru.autouchet.app.util.parseAmount
import java.util.Locale
import kotlin.math.abs

/** Диалог добавления или редактирования записи о ремонте. */
@Composable
fun EntryDialog(
    entry: RepairEntry?,
    onDismiss: () -> Unit,
    onSave: (car: String, plate: String, work: String, cost: Double) -> Unit
) {
    var car by rememberSaveable { mutableStateOf(entry?.car ?: "") }
    var plate by rememberSaveable { mutableStateOf(entry?.plate ?: "") }
    var workValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(WorkList.initialValue(entry?.work ?: ""))
    }
    var costText by rememberSaveable { mutableStateOf(entry?.let { formatCostForInput(it.cost) } ?: "") }
    var carError by rememberSaveable { mutableStateOf(false) }
    var costError by rememberSaveable { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val submit = {
        val carOk = car.isNotBlank()
        val cost = parseAmount(costText)
        carError = !carOk
        costError = cost == null
        if (carOk && cost != null) {
            val work = WorkList.normalizeForSave(workValue.text)
            onSave(car.trim(), plate.trim().uppercase(), work, cost)
        }
    }

    val carSupport: @Composable (() -> Unit)? =
        if (carError) {
            { Text("Укажите марку и модель автомобиля") }
        } else null
    val costSupport: @Composable (() -> Unit)? =
        if (costError) {
            { Text("Введите стоимость числом, например 5000") }
        } else null

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .imePadding()
                .widthIn(max = 560.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (entry == null) "Новый ремонт" else "Редактировать запись",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Закрыть")
                    }
                }

                OutlinedTextField(
                    value = car,
                    onValueChange = {
                        car = it
                        if (it.isNotBlank()) carError = false
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    label = { Text("Автомобиль") },
                    placeholder = { Text("Например, Kia Rio") },
                    leadingIcon = { Icon(Icons.Default.DirectionsCar, contentDescription = null) },
                    isError = carError,
                    supportingText = carSupport,
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Next
                    )
                )

                OutlinedTextField(
                    value = plate,
                    onValueChange = { plate = it.uppercase(Locale.ROOT) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Госномер (необязательно)") },
                    placeholder = { Text("А123ВС 77") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Next
                    )
                )

                OutlinedTextField(
                    value = workValue,
                    onValueChange = { newValue ->
                        workValue = WorkList.onValueChange(workValue, newValue)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Выполненные работы") },
                    placeholder = { Text("Замена масла, фильтров…") },
                    supportingText = { Text("Ввод на клавиатуре — новый пункт списка") },
                    minLines = 3,
                    maxLines = 8,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences
                    )
                )

                OutlinedTextField(
                    value = costText,
                    onValueChange = { input ->
                        val filtered = input.filter { it.isDigit() || it == ',' || it == '.' || it == ' ' }
                        costText = filtered
                        costError = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Стоимость ремонта") },
                    placeholder = { Text("5000") },
                    suffix = { Text("₽") },
                    isError = costError,
                    supportingText = costSupport,
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    textStyle = MaterialTheme.typography.titleMedium,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() })
                )

                Spacer(Modifier.padding(top = 2.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Отмена")
                    }
                    Button(
                        onClick = { submit() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (entry == null) Icons.Default.Check else Icons.Default.Edit,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (entry == null) "Добавить" else "Сохранить")
                    }
                }
            }
        }
    }
}

private fun formatCostForInput(cost: Double): String {
    val rounded = (cost * 100).toLong() / 100.0
    return if (abs(rounded - rounded.toLong()) < 1e-9) {
        rounded.toLong().toString()
    } else {
        String.format(Locale.ROOT, "%.2f", rounded).trimEnd('0').trimEnd('.').replace('.', ',')
    }
}
