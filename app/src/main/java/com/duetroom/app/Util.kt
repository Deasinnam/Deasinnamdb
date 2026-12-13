package com.duetroom.app

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** D1 stores "YYYY-MM-DD HH:MM:SS" in UTC; ISO strings are accepted too. */
fun parseTime(s: String?): ZonedDateTime? {
    if (s.isNullOrBlank()) return null
    val iso = if (s.contains('T')) s else s.trim().replace(' ', 'T')
    return runCatching { OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()) }.getOrNull()
        ?: runCatching { Instant.parse(if (iso.endsWith("Z")) iso else iso + "Z").atZone(ZoneId.systemDefault()) }.getOrNull()
}

private val TIME_FMT = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN)
private val DATE_FMT = DateTimeFormatter.ofPattern("yyyy년 M월 d일 EEEE", Locale.KOREAN)
private val SHORT_DATE_FMT = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)

fun formatTime(s: String?): String = parseTime(s)?.format(TIME_FMT) ?: ""

fun dayKey(s: String?): LocalDate? = parseTime(s)?.toLocalDate()

fun formatDay(d: LocalDate): String {
    val today = LocalDate.now()
    return when (d) {
        today -> "오늘"
        today.minusDays(1) -> "어제"
        else -> d.format(DATE_FMT)
    }
}

fun formatRelative(s: String?): String {
    val t = parseTime(s) ?: return ""
    val d = t.toLocalDate()
    val today = LocalDate.now()
    return when (d) {
        today -> t.format(TIME_FMT)
        today.minusDays(1) -> "어제"
        else -> d.format(SHORT_DATE_FMT)
    }
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1fMB", bytes / 1024.0 / 1024.0)
    bytes >= 1024 -> "${bytes / 1024}KB"
    else -> "${bytes}B"
}
