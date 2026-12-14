package com.warmuptime.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/** Числа сравниваются по значению: «80», «80.0» и «80,0» — одно и то же. */
fun sameNumber(a: String, b: String): Boolean =
    a.trim().replace(',', '.').toDoubleOrNull() == b.trim().replace(',', '.').toDoubleOrNull()

fun sameText(a: String, b: String): Boolean = a.trim() == b.trim()

/**
 * Что показать в поле профиля, когда в хранилище пришло значение [incoming] (например, после синхронизации).
 * [base] — значение, с которого поле начиналось. Если пользователь поле не менял (или уже ввёл то же самое),
 * поле принимает новое значение; начатую правку не затираем.
 */
fun mergeProfileField(current: String, base: String, incoming: String, same: (String, String) -> Boolean): String =
    if (same(current, base) || same(current, incoming)) incoming else current

/** Состояние текстового поля, которое следит за значением профиля и не теряет правку пользователя (D-09). */
@Composable
fun rememberProfileField(incoming: String, same: (String, String) -> Boolean): MutableState<String> {
    val state = rememberSaveable { mutableStateOf(incoming) }
    var base by rememberSaveable { mutableStateOf(incoming) }
    LaunchedEffect(incoming) {
        state.value = mergeProfileField(state.value, base, incoming, same)
        base = incoming
    }
    return state
}
