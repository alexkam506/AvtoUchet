package ru.autouchet.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.autouchet.app.data.RepairEntry
import ru.autouchet.app.data.WorkLine
import ru.autouchet.app.util.WorkList
import ru.autouchet.app.util.formatMoney
import ru.autouchet.app.util.parseAmount
import java.util.Locale

private val NumberColumnWidth = 22.dp
private val PriceColumnWidth = 74.dp
private val RemoveColumnWidth = 32.dp
private val RowSpacing = 6.dp
private val WorkFieldHeight = 48.dp

/** Состояние одной строки работы в диалоге: ключ для фокуса, название и текст цены. */
private data class WorkRowState(
    val key: Long,
    val title: String = "",
    val price: String = ""
)

private enum class RowField { Title, Price }

private data class PendingFocus(val key: Long, val field: RowField)

private class RowFocus {
    val title = FocusRequester()
    val price = FocusRequester()
}

private val WorkRowsSaver: Saver<List<WorkRowState>, Any> = listSaver(
    save = { rows -> rows.flatMap { listOf(it.key.toString(), it.title, it.price) } },
    restore = { saved ->
        saved.chunked(3).mapNotNull { parts ->
            if (parts.size == 3) {
                WorkRowState(
                    key = parts[0].toLongOrNull() ?: 0L,
                    title = parts[1],
                    price = parts[2]
                )
            } else {
                null
            }
        }
    }
)

/** Диалог добавления или редактирования записи о ремонте. */
@Composable
fun EntryDialog(
    entry: RepairEntry?,
    onDismiss: () -> Unit,
    onSave: (car: String, plate: String, workLines: List<WorkLine>) -> Unit
) {
    var car by rememberSaveable { mutableStateOf(entry?.car ?: "") }
    var plate by rememberSaveable { mutableStateOf(entry?.plate ?: "") }

    val initialRows = remember {
        WorkList.linesForEditing(entry)
            .mapIndexed { index, line ->
                WorkRowState(
                    key = index.toLong(),
                    title = line.title,
                    price = if (line.price == 0.0) "" else WorkList.formatPrice(line.price)
                )
            }
            .ifEmpty { listOf(WorkRowState(key = 0L)) }
    }
    var rows by rememberSaveable(stateSaver = WorkRowsSaver) { mutableStateOf(initialRows) }
    var nextKey by rememberSaveable {
        mutableLongStateOf((initialRows.maxOfOrNull { it.key } ?: 0L) + 1L)
    }
    var carError by rememberSaveable { mutableStateOf(false) }
    var workError by rememberSaveable { mutableStateOf("") }

    val rowFocus = remember { mutableMapOf<Long, RowFocus>() }
    var pendingFocus by remember { mutableStateOf<PendingFocus?>(null) }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(pendingFocus) {
        val target = pendingFocus ?: return@LaunchedEffect
        val focus = rowFocus[target.key]
        if (focus == null) {
            pendingFocus = null
            return@LaunchedEffect
        }
        withFrameNanos { }
        when (target.field) {
            RowField.Title -> runCatching { focus.title.requestFocus() }
            RowField.Price -> runCatching { focus.price.requestFocus() }
        }
        if (pendingFocus == target) pendingFocus = null
    }

    fun updateRow(index: Int, transform: (WorkRowState) -> WorkRowState) {
        if (index !in rows.indices) return
        rows = rows.toMutableList().also { it[index] = transform(it[index]) }
    }

    fun addRowAfter(index: Int) {
        val newRow = WorkRowState(key = nextKey)
        nextKey += 1L
        val insertAt = (index + 1).coerceIn(0, rows.size)
        rows = rows.toMutableList().also { it.add(insertAt, newRow) }
        pendingFocus = PendingFocus(newRow.key, RowField.Title)
    }

    fun removeRowAt(index: Int) {
        if (rows.size <= 1 || index !in rows.indices) return
        val remaining = rows.toMutableList().also { it.removeAt(index) }
        rows = remaining
        if (index > 0) {
            pendingFocus = PendingFocus(remaining[index - 1].key, RowField.Price)
        } else {
            pendingFocus = PendingFocus(remaining.first().key, RowField.Title)
        }
    }

    val totalCost = rows.sumOf { row ->
        if (row.price.isBlank()) 0.0 else (parseAmount(row.price) ?: 0.0)
    }

    val submit = {
        val carOk = car.isNotBlank()
        carError = !carOk

        var invalidPrice = false
        var priceWithoutTitle = false
        val lines = mutableListOf<WorkLine>()
        rows.forEach { row ->
            val title = row.title.trim()
            val priceText = row.price.trim()
            val price = if (priceText.isEmpty()) 0.0 else parseAmount(priceText)
            when {
                price == null -> invalidPrice = true
                price > 0.0 && title.isEmpty() -> priceWithoutTitle = true
                title.isNotEmpty() -> lines += WorkLine(title = title, price = price)
            }
        }
        workError = when {
            invalidPrice -> "Проверьте цену: число до ${WorkList.MAX_PRICE_CHARS} символов"
            priceWithoutTitle -> "Укажите название работы для каждой цены"
            else -> ""
        }
        if (carOk && workError.isEmpty()) {
            onSave(car.trim(), plate.trim().uppercase(), lines)
        }
    }

    val carSupport: @Composable (() -> Unit)? =
        if (carError) {
            { Text("Укажите марку и модель автомобиля") }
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
                    .padding(horizontal = 20.dp, vertical = 24.dp)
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

                Column(verticalArrangement = Arrangement.spacedBy(RowSpacing)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RowSpacing)
                    ) {
                        Spacer(Modifier.width(NumberColumnWidth))
                        Text(
                            text = "Выполненные работы",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Цена, ₽",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            modifier = Modifier.width(PriceColumnWidth)
                        )
                        Spacer(Modifier.width(RemoveColumnWidth))
                    }

                    rows.forEachIndexed { index, row ->
                        val focus = rowFocus.getOrPut(row.key) { RowFocus() }
                        val priceValue = if (row.price.isBlank()) 0.0 else (parseAmount(row.price) ?: 0.0)
                        val rowPriceError = workError.isNotEmpty() &&
                            row.title.isBlank() && priceValue > 0.0

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RowSpacing)
                        ) {
                            Text(
                                text = "${index + 1}.",
                                modifier = Modifier.width(NumberColumnWidth),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            WorkCellField(
                                value = row.title,
                                onValueChange = { input ->
                                    updateRow(index) {
                                        it.copy(title = input.replace("\n", " ").replace("\r", ""))
                                    }
                                    workError = ""
                                },
                                modifier = Modifier.weight(1f),
                                placeholder = if (index == 0) "Название работы" else "",
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = ImeAction.Next
                                ),
                                keyboardActions = KeyboardActions(onNext = {
                                    pendingFocus = PendingFocus(row.key, RowField.Price)
                                }),
                                focusRequester = focus.title,
                                onPreviewKeyEvent = { event ->
                                    if (event.type == KeyEventType.KeyDown &&
                                        event.key == Key.Backspace &&
                                        row.title.isEmpty() &&
                                        rows.size > 1
                                    ) {
                                        removeRowAt(index)
                                        true
                                    } else {
                                        false
                                    }
                                }
                            )
                            WorkCellField(
                                value = row.price,
                                onValueChange = { input ->
                                    val sanitized = WorkList.sanitizePriceInput(row.price, input)
                                    if (sanitized != null) {
                                        updateRow(index) { it.copy(price = sanitized) }
                                        workError = ""
                                    }
                                },
                                modifier = Modifier.width(PriceColumnWidth),
                                placeholder = "0",
                                textAlign = TextAlign.End,
                                isError = rowPriceError,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                    imeAction = ImeAction.Next
                                ),
                                keyboardActions = KeyboardActions(onNext = {
                                    val next = rows.getOrNull(index + 1)
                                    if (next != null) {
                                        pendingFocus = PendingFocus(next.key, RowField.Title)
                                    } else {
                                        addRowAfter(index)
                                    }
                                }),
                                focusRequester = focus.price,
                                onPreviewKeyEvent = { event ->
                                    if (event.type == KeyEventType.KeyDown &&
                                        event.key == Key.Backspace &&
                                        row.price.isEmpty()
                                    ) {
                                        pendingFocus = PendingFocus(row.key, RowField.Title)
                                        true
                                    } else {
                                        false
                                    }
                                }
                            )
                            if (rows.size > 1) {
                                Box(
                                    modifier = Modifier
                                        .size(RemoveColumnWidth)
                                        .clip(CircleShape)
                                        .clickable { removeRowAt(index) }
                                        .semantics {
                                            contentDescription = "Удалить работу ${index + 1}"
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else {
                                Spacer(Modifier.width(RemoveColumnWidth))
                            }
                        }
                    }

                    if (workError.isNotEmpty()) {
                        Text(
                            text = workError,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }

                    TextButton(
                        onClick = { addRowAfter(rows.lastIndex) },
                        modifier = Modifier.height(36.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Добавить работу", style = MaterialTheme.typography.labelLarge)
                    }
                }

                OutlinedTextField(
                    value = formatMoney(totalCost),
                    onValueChange = {},
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Стоимость ремонта") },
                    supportingText = { Text("Сумма цен всех работ") },
                    singleLine = true,
                    readOnly = true,
                    enabled = false,
                    shape = RoundedCornerShape(14.dp),
                    textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    colors = OutlinedTextFieldDefaults.colors(
                        disabledTextColor = MaterialTheme.colorScheme.onSurface,
                        disabledBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        disabledSupportingTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        disabledContainerColor = Color.Transparent
                    )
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

/**
 * Компактное поле ячейки таблицы работ: без плавающей подписи, чтобы строка
 * «номер — работа — цена» помещалась в две колонки.
 */
@Composable
private fun WorkCellField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    textAlign: TextAlign = TextAlign.Start,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    focusRequester: FocusRequester? = null,
    onPreviewKeyEvent: ((KeyEvent) -> Boolean)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val borderColor = when {
        isError -> MaterialTheme.colorScheme.error
        focused -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outline
    }
    val alignment = if (textAlign == TextAlign.End) Alignment.CenterEnd else Alignment.CenterStart

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .then(if (onPreviewKeyEvent != null) Modifier.onPreviewKeyEvent(onPreviewKeyEvent) else Modifier)
            .height(WorkFieldHeight),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = textAlign
        ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        interactionSource = interactionSource,
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = if (focused || isError) 1.5.dp else 1.dp,
                        color = borderColor,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 8.dp),
                contentAlignment = alignment
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        maxLines = 1
                    )
                }
                innerTextField()
            }
        }
    )
}
