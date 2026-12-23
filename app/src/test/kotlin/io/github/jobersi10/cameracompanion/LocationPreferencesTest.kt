package io.github.jobersi10.cameracompanion

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocationPreferencesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val store by lazy { PreferenceDataStoreFactory.create { File(folder.root, "test.preferences_pb") } }

    @Test
    fun `starting without the old switch changes nothing`() = runBlocking {
        val preferences = AppPreferences(store)
        preferences.adoptOldLocationSwitch("a")
        assertEquals(emptySet<String>(), preferences.locationCameras.first())
    }

    @Test
    fun `the old switch is taken over once, and cameras are switched one by one`() = runBlocking {
        val preferences = AppPreferences(store)
        store.edit { it[booleanPreferencesKey("location")] = true }
        preferences.adoptOldLocationSwitch("a")
        preferences.setLocation("b", true)
        preferences.setLocation("a", false)
        preferences.adoptOldLocationSwitch("a")
        assertEquals(setOf("b"), preferences.locationCameras.first())
    }
}
