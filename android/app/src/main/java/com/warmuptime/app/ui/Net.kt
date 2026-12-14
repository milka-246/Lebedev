package com.warmuptime.app.ui

import android.content.Context
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Выполнить сетевой вызов в фоне и вернуть результат без исключений. */
suspend fun <T> io(block: () -> T): Result<T> = withContext(Dispatchers.IO) { runCatching(block) }

fun Context.toast(message: String?) = Toast.makeText(this, message ?: "Ошибка", Toast.LENGTH_LONG).show()

private val DATE_TIME = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.forLanguageTag("ru"))

/** "2026-11-08T07:00:00Z" → "8 нояб., 10:00" в часовом поясе телефона. */
fun formatIsoLocal(iso: String): String =
    runCatching { Instant.parse(iso).atZone(ZoneId.systemDefault()).format(DATE_TIME) }.getOrDefault(iso)

fun formatMillisLocal(millis: Long): String =
    if (millis <= 0) "никогда" else Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DATE_TIME)

/** Смещение часового пояса для статистики по дням на сервере. */
fun tzOffsetMinutes(): Int = ZoneId.systemDefault().rules.getOffset(Instant.now()).totalSeconds / 60
