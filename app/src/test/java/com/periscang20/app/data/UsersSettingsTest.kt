package com.periscang20.app.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.periscang20.app.data.settings.SettingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Liste des utilisateurs enregistrés : ajout, doublons, sélection, retrait. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class UsersSettingsTest {
    @Test
    fun users_addSelectRemove() = runBlocking<Unit> {
        val repo = SettingsRepository(ApplicationProvider.getApplicationContext())
        assertTrue(repo.addUser("Julien"))
        assertTrue(repo.addUser("  Sophie   Martin "))
        assertFalse(repo.addUser("julien"))
        assertFalse(repo.addUser("   "))
        var s = repo.current()
        assertEquals(listOf("Julien", "Sophie Martin"), s.users)
        assertEquals("Sophie Martin", s.serviceName) // le dernier ajouté est sélectionné

        repo.selectUser("Julien")
        assertEquals("Julien", repo.current().serviceName)

        repo.removeUser("Julien")
        s = repo.current()
        assertEquals(listOf("Sophie Martin"), s.users)
        assertEquals("Sophie Martin", s.serviceName) // l'utilisateur courant retiré est remplacé
    }
}
