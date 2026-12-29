package ru.autouchet.app.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * Нумерованный список выполненных работ.
 *
 * Каждая строка текста хранится как пункт списка: «1. Замена масла», «2. Фильтры».
 * Поле всегда содержит хотя бы пустой первый пункт «1. », а нажатие «Ввод» на клавиатуре
 * добавляет следующую строку с очередным номером.
 */
object WorkList {

    /** Шаблон префикса пункта: необязательные пробелы, номер, точка и один пробел. */
    private val PREFIX = Regex("^[ \\t]*\\d+\\.(?!\\d)[ \\t]?")

    private const val FIRST_ITEM = "1. "

    private data class Line(
        val start: Int,
        val end: Int,
        val contentStart: Int,
        val content: String
    )

    /** Начальное значение поля для нового ремонта или для редактирования существующего. */
    fun initialValue(existing: String = ""): TextFieldValue {
        val formatted = formatForEditing(existing)
        return TextFieldValue(formatted, TextRange(formatted.length))
    }

    /** Приводит сохранённый текст к нумерованному списку для показа в поле ввода. */
    fun formatForEditing(existing: String): String {
        val items = parse(normalize(existing)).map { it.content }
        if (items.isEmpty()) return FIRST_ITEM
        return build(items)
    }

    /** Текст для сохранения: без пустых пунктов, с последовательной нумерацией с 1. */
    fun normalizeForSave(text: String): String {
        val items = parse(normalize(text))
            .map { it.content.trim() }
            .filter { it.isNotEmpty() }
        if (items.isEmpty()) return ""
        return build(items)
    }

    /**
     * Обрабатывает ввод в поле «Выполненные работы».
     *
     * После любого изменения строки заново нумеруются с 1, поэтому новая строка,
     * вставленная в середину списка, автоматически сдвигает номера следующих пунктов.
     * Курсор при этом остаётся на том же месте содержимого.
     */
    fun onValueChange(oldValue: TextFieldValue, newValue: TextFieldValue): TextFieldValue {
        val oldRaw = normalize(oldValue.text)
        val raw = normalize(newValue.text)
        val oldLines = parse(oldRaw)
        val newLines = parse(raw)

        val oldSelection = oldValue.selection
        val newSelection = newValue.selection
        val oldCursor = oldSelection.end
        val newCursor = newSelection.end
        val isDeletion = raw.length < oldRaw.length
        val isSingleBackspace = isDeletion &&
            oldSelection.collapsed && newSelection.collapsed &&
            oldCursor > 0 && newCursor == oldCursor - 1 &&
            raw == oldRaw.removeRange(oldCursor - 1, oldCursor)

        // Backspace сразу после номера не должен ломать префикс «2. ».
        if (isSingleBackspace) {
            val line = oldLines.lastOrNull { it.start <= oldCursor } ?: oldLines.last()
            if (oldCursor == line.contentStart) {
                if (line.content.isBlank()) {
                    if (oldLines.size > 1) {
                        val index = oldLines.indexOf(line)
                        val remaining = oldLines.filterIndexed { i, _ -> i != index }
                        return removeLine(remaining, index)
                    }
                    return TextFieldValue(oldRaw, TextRange(oldCursor))
                }
                return TextFieldValue(oldRaw, TextRange(oldCursor))
            }
        }

        // При удалении пустой пункт списка исчезает, а не остаётся строкой «2. ».
        val removedRange = if (isDeletion) {
            val changedStart = minOf(newSelection.start, newSelection.end)
            val changedEnd = maxOf(newSelection.start, newSelection.end)
            changedStart..changedEnd
        } else {
            null
        }
        val keptIndices = newLines.indices.filter { index ->
            val line = newLines[index]
            if (!isDeletion || line.content.isNotBlank()) return@filter true
            val changed = removedRange ?: return@filter true
            // Пустой пункт исчезает, только если удаление затронуло именно его.
            val touched = changed.first <= line.end && changed.last >= line.start
            !touched
        }
        if (keptIndices.isEmpty()) {
            return TextFieldValue(FIRST_ITEM, TextRange(FIRST_ITEM.length))
        }

        val items = keptIndices.map { newLines[it].content }
        val formatted = build(items)
        val newIndexByOldIndex = IntArray(newLines.size) { -1 }
        keptIndices.forEachIndexed { newIndex, oldIndex -> newIndexByOldIndex[oldIndex] = newIndex }

        val contentStarts = IntArray(items.size)
        var offset = 0
        for (index in items.indices) {
            offset += "${index + 1}. ".length
            contentStarts[index] = offset
            offset += items[index].length + 1
        }

        fun mapPosition(position: Int): Int {
            val clamped = position.coerceIn(0, raw.length)
            val lineIndex = newLines.indexOfLast { it.start <= clamped }.coerceAtLeast(0)
            val line = newLines[lineIndex]
            val newIndex = newIndexByOldIndex[lineIndex]
            if (newIndex >= 0) {
                return if (clamped <= line.contentStart) {
                    contentStarts[newIndex]
                } else {
                    contentStarts[newIndex] +
                        (clamped - line.contentStart).coerceAtMost(line.content.length)
                }
            }
            for (index in lineIndex + 1 until newLines.size) {
                val next = newIndexByOldIndex[index]
                if (next >= 0) return contentStarts[next]
            }
            for (index in lineIndex - 1 downTo 0) {
                val previous = newIndexByOldIndex[index]
                if (previous >= 0) return contentStarts[previous] + items[previous].length
            }
            return formatted.length
        }

        val mappedStart = mapPosition(newSelection.start)
        val mappedEnd = mapPosition(newSelection.end)
        val selection = if (mappedStart <= mappedEnd) {
            TextRange(mappedStart, mappedEnd)
        } else {
            TextRange(mappedEnd, mappedStart)
        }
        // Сохраняем область ввода клавиатуры (composition), иначе подсказки и автозамена
        // вставляют слово поверх уже набранного фрагмента и он дублируется.
        val composition = newValue.composition?.let { range ->
            val start = mapPosition(range.start)
            val end = mapPosition(range.end)
            if (start <= end) TextRange(start, end) else TextRange(end, start)
        }
        return TextFieldValue(formatted, selection, composition)
    }

    private fun removeLine(remaining: List<Line>, removedIndex: Int): TextFieldValue {
        val items = remaining.map { it.content }
        val formatted = build(items)
        // Курсор — в конец предыдущего пункта (или в начало следующего, если удалён первый).
        val targetContentEnd: Int = if (removedIndex > 0) {
            val newIndex = removedIndex - 1
            var offset = 0
            for (index in 0 until newIndex) {
                offset += "${index + 1}. ".length + items[index].length + 1
            }
            offset + "${newIndex + 1}. ".length + items[newIndex].length
        } else {
            if (items.isNotEmpty()) "1. ".length else formatted.length
        }
        return TextFieldValue(formatted, TextRange(targetContentEnd.coerceIn(0, formatted.length)))
    }

    private fun build(items: List<String>): String {
        val builder = StringBuilder()
        items.forEachIndexed { index, content ->
            if (index > 0) builder.append('\n')
            builder.append(index + 1).append(". ").append(content)
        }
        return builder.toString()
    }

    private fun parse(raw: String): List<Line> {
        val lines = mutableListOf<Line>()
        var start = 0
        while (true) {
            val newline = raw.indexOf('\n', start)
            val end = if (newline < 0) raw.length else newline
            val rawLine = raw.substring(start, end)
            val match = PREFIX.find(rawLine)
            val contentStartInLine = if (match != null) match.range.last + 1 else 0
            lines += Line(
                start = start,
                end = end,
                contentStart = start + contentStartInLine,
                content = rawLine.substring(contentStartInLine)
            )
            if (newline < 0) break
            start = newline + 1
        }
        return lines
    }

    private fun normalize(text: String): String =
        text.replace("\r\n", "\n").replace('\r', '\n')
}
