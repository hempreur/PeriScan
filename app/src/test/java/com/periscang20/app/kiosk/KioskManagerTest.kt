package com.periscang20.app.kiosk

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class KioskManagerTest {
    @Test
    fun homeAlias_canBeEnabledAndDisabled() {
        val k = KioskManager(ApplicationProvider.getApplicationContext())
        k.setHomeEnabled(true)
        assertTrue(k.isHomeEnabled())
        k.setHomeEnabled(false)
        assertFalse(k.isHomeEnabled())
    }

    @Test
    fun pin_rulesAndHash() {
        assertTrue(KioskManager.isValidPin("1234"))
        assertTrue(KioskManager.isValidPin("12345678"))
        assertFalse(KioskManager.isValidPin("123"))
        assertFalse(KioskManager.isValidPin("12a4"))
        assertEquals(KioskManager.hashPin("2580"), KioskManager.hashPin("2580"))
        assertNotEquals(KioskManager.hashPin("2580"), KioskManager.hashPin("2581"))
        assertFalse(KioskManager.hashPin("2580").contains("2580"))
    }
}
