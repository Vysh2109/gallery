package com.vyshnav.gallery.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private val zone: ZoneId get() = ZoneId.systemDefault()
private val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMM")
private val dayYearFmt = DateTimeFormatter.ofPattern("EEE, d MMM yyyy")
private val monthYearFmt = DateTimeFormatter.ofPattern("MMMM yyyy")
private val fullFmt = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")
private val shortFmt = DateTimeFormatter.ofPattern("d MMM yyyy")
private val timeFmt = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

fun toLocalDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

fun dayLabel(day: LocalDate, today: LocalDate): String = when {
    day == today -> "Today"
    day == today.minusDays(1) -> "Yesterday"
    day.year == today.year -> day.format(dayFmt)
    else -> day.format(dayYearFmt)
}

fun monthYear(ms: Long): String = toLocalDate(ms).format(monthYearFmt)
fun fullDate(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).format(fullFmt)
fun shortDate(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).format(shortFmt)
fun timeOfDay(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).format(timeFmt)

fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var i = 0
    while (value >= 1024 && i < units.lastIndex) {
        value /= 1024
        i++
    }
    return if (value >= 100) String.format(Locale.getDefault(), "%.0f %s", value, units[i])
    else String.format(Locale.getDefault(), "%.1f %s", value, units[i])
}

fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}
