package com.warmuptime.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Регрессия D-09: поля профиля в «Настройках» следуют за изменениями с сервера. */
class ProfileFieldsTest {

    @Test
    fun untouchedFieldTakesServerValue() {
        assertEquals("75.0", mergeProfileField(current = "82.0", base = "82.0", incoming = "75.0", same = ::sameNumber))
    }

    @Test
    fun userEditIsKept() {
        assertEquals("79", mergeProfileField(current = "79", base = "82.0", incoming = "75.0", same = ::sameNumber))
    }

    @Test
    fun savedValueIsNormalized() {
        // Пользователь ввёл «80», сохранил — в хранилище 80.0: поле не считается изменённым.
        assertEquals("80.0", mergeProfileField(current = "80", base = "82.0", incoming = "80.0", same = ::sameNumber))
    }

    @Test
    fun textFieldsIgnoreSurroundingSpaces() {
        assertEquals("Новая цель", mergeProfileField("Цель ", "Цель", "Новая цель", ::sameText))
        assertEquals("Моя правка", mergeProfileField("Моя правка", "Цель", "Новая цель", ::sameText))
    }

    @Test
    fun numberComparison() {
        assertTrue(sameNumber("80,0", "80.0"))
        assertTrue(sameNumber("", " "))
    }
}
