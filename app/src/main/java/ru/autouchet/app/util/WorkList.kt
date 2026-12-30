package ru.autouchet.app.util

import ru.autouchet.app.data.RepairEntry
import ru.autouchet.app.data.WorkLine
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Список выполненных работ: каждая строка — название работы и её цена.
 *
 * В сохраняемом тексте [RepairEntry.work] работы по-прежнему хранятся нумерованным
 * списком («1. Замена масла\n2. Фильтры»), а разбивка по ценам — в [RepairEntry.workLines].
 */
object WorkList {

    /** Максимальная длина цены одной работы в поле ввода — 6 символов. */
    const val MAX_PRICE_CHARS = 6

    /** Префикс пункта: необязательные пробелы, номер, точка и один пробел. */
    private val PREFIX = Regex("^[ \\t]*\\d+\\.(?!\\d)[ \\t]?")

    /** Разбирает сохранённый текст работ на названия без номеров. */
    fun parseTitles(text: String): List<String> =
        text.replace("\r\n", "\n").replace('\r', '\n')
            .split('\n')
            .map { line -> PREFIX.replaceFirst(line, "").trim() }
            .filter { it.isNotEmpty() }

    /** Собирает нумерованный текст работ: «1. Замена масла\n2. Фильтры». */
    fun buildText(titles: List<String>): String =
        titles.mapIndexed { index, title -> "${index + 1}. $title" }.joinToString("\n")

    /**
     * Строки работ для диалога редактирования. Для старых записей без разбивки по ценам
     * вся сохранённая стоимость переносится в первую работу.
     */
    fun linesForEditing(entry: RepairEntry?): List<WorkLine> {
        if (entry == null) return listOf(WorkLine())
        if (entry.workLines.isNotEmpty()) return entry.workLines
        val titles = parseTitles(entry.work)
        if (titles.isEmpty()) {
            return if (entry.cost != 0.0) listOf(WorkLine(price = entry.cost)) else listOf(WorkLine())
        }
        return titles.mapIndexed { index, title ->
            WorkLine(title = title, price = if (index == 0) entry.cost else 0.0)
        }
    }

    /** Убирает пустые работы; названия обрезает по краям. */
    fun normalizeLines(lines: List<WorkLine>): List<WorkLine> =
        lines.mapNotNull { line ->
            val title = line.title.trim()
            if (title.isEmpty()) null else WorkLine(title = title, price = line.price)
        }

    /** Суммарная стоимость всех работ. */
    fun totalCost(lines: List<WorkLine>): Double = lines.sumOf { it.price }

    /** Цена для поля ввода: «5000», «1250,5». */
    fun formatPrice(price: Double): String {
        val rounded = (price * 100.0).roundToLong() / 100.0
        return if (abs(rounded - rounded.toLong()) < 1e-9) {
            rounded.toLong().toString()
        } else {
            String.format(Locale.ROOT, "%.2f", rounded).trimEnd('0').trimEnd('.').replace('.', ',')
        }
    }

    /**
     * Приводит ввод цены к допустимому виду: только цифры и один разделитель дробной части
     * (запятая или точка), не больше [MAX_PRICE_CHARS] символов. Если ввод нужно отклонить,
     * возвращает null.
     */
    fun sanitizePriceInput(current: String, input: String): String? {
        val cleaned = buildString {
            var separatorSeen = false
            for (ch in input) {
                when {
                    ch.isDigit() -> append(ch)
                    (ch == ',' || ch == '.') && !separatorSeen -> {
                        append(',')
                        separatorSeen = true
                    }
                }
            }
        }
        if (cleaned.startsWith(",")) return null
        val comma = cleaned.indexOf(',')
        val limited = if (comma > 0 && cleaned.length - comma - 1 > 2) {
            cleaned.substring(0, comma + 3)
        } else {
            cleaned
        }
        if (limited.length > MAX_PRICE_CHARS) {
            // Длинное значение могло остаться от старой записи: не даём его удлинить,
            // но разрешаем стирать символы.
            if (current.length <= MAX_PRICE_CHARS || limited.length >= current.length) return null
        }
        return limited
    }
}
