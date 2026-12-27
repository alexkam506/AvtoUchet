package ru.autouchet.app.util

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

private val RU: Locale = Locale.forLanguageTag("ru-RU")

private val DAY_TITLE = DateTimeFormatter.ofPattern("EEEE, d MMMM", RU)
private val DAY_SHORT = DateTimeFormatter.ofPattern("d MMMM", RU)
private val DATE_FULL = DateTimeFormatter.ofPattern("d MMMM yyyy", RU)
private val WEEKDAY_SHORT = DateTimeFormatter.ofPattern("EE", RU)
private val TIME = DateTimeFormatter.ofPattern("HH:mm", RU)

/** Сумма в рублях: «12 500 ₽», «12 500,50 ₽». */
fun formatMoney(amount: Double): String {
    val rounded = (amount * 100.0).roundToLong() / 100.0
    val whole = abs(rounded - rounded.toLong()) < 1e-9
    val nf = NumberFormat.getCurrencyInstance(RU)
    nf.minimumFractionDigits = 0
    nf.maximumFractionDigits = if (whole) 0 else 2
    return nf.format(rounded).replace('\u00A0', ' ').replace('\u202F', ' ')
}

/** Короткая подпись для графика: «12,5 тыс.», «125 тыс.», «850». */
fun formatMoneyCompact(amount: Double): String {
    if (amount <= 0.0) return "0"
    return when {
        amount >= 1_000_000 -> {
            val v = amount / 1_000_000
            "${trimNumber(v)} млн"
        }
        amount >= 100_000 -> "${(amount / 1000).roundToLong()} тыс."
        amount >= 10_000 -> "${trimNumber(amount / 1000)} тыс."
        else -> NumberFormat.getIntegerInstance(RU).format(amount.roundToLong())
    }
}

private fun trimNumber(value: Double): String {
    val rounded = (value * 10).roundToLong() / 10.0
    val text = if (abs(rounded - rounded.toLong()) < 1e-9) rounded.toLong().toString() else rounded.toString()
    return text.replace('.', ',')
}

/** Разбор введённой суммы. Принимает «12500», «12 500», «12500,50». */
fun parseAmount(raw: String): Double? {
    val cleaned = raw.trim()
        .replace(" ", "")
        .replace("\u00A0", "")
        .replace("\u202F", "")
        .replace(",", ".")
        .replace("₽", "")
    if (cleaned.isEmpty()) return null
    val value = cleaned.toDoubleOrNull() ?: return null
    if (value.isNaN() || value.isInfinite() || value < 0.0) return null
    return value
}

fun formatDayTitle(date: LocalDate): String =
    date.format(DAY_TITLE).replaceFirstChar { it.titlecase(RU) }

fun formatDayShort(date: LocalDate): String = date.format(DAY_SHORT)

fun formatDateFull(date: LocalDate): String = date.format(DATE_FULL)

fun formatWeekdayShort(date: LocalDate): String =
    date.format(WEEKDAY_SHORT).replace(".", "").replaceFirstChar { it.titlecase(RU) }

fun formatPeriod(start: LocalDate, end: LocalDate): String = when {
    start == end -> formatDateFull(end)
    start.year != end.year -> "${formatDateFull(start)} — ${formatDateFull(end)}"
    start.month == end.month -> "${start.dayOfMonth} – ${formatDateFull(end)}"
    else -> "${formatDayShort(start)} – ${formatDateFull(end)}"
}

fun formatTime(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(TIME)

/** «1 автомобиль», «2 автомобиля», «5 автомобилей». */
fun pluralCars(n: Int): String {
    val mod100 = n % 100
    val mod10 = n % 10
    return when {
        mod100 in 11..14 -> "автомобилей"
        mod10 == 1 -> "автомобиль"
        mod10 in 2..4 -> "автомобиля"
        else -> "автомобилей"
    }
}

/** «1 запись», «2 записи», «5 записей». */
fun pluralRecords(n: Int): String {
    val mod100 = n % 100
    val mod10 = n % 10
    return when {
        mod100 in 11..14 -> "записей"
        mod10 == 1 -> "запись"
        mod10 in 2..4 -> "записи"
        else -> "записей"
    }
}
