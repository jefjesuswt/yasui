package com.yasui

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.yasui.data.DataStoreAppearanceRepository
import com.yasui.domain.Appearance
import com.yasui.domain.Seed
import com.yasui.domain.ThemeMode
import com.yasui.domain.enumOrDefault
import java.io.File
import kotlin.io.path.createTempDirectory
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class AppearanceTest {
    @Test fun darkFor() {
        assertFalse(Appearance(themeMode = ThemeMode.LIGHT).isDark(systemDark = true))
        assertTrue(Appearance(themeMode = ThemeMode.DARK).isDark(systemDark = false))
        assertTrue(Appearance(themeMode = ThemeMode.SYSTEM).isDark(systemDark = true))
        assertFalse(Appearance(themeMode = ThemeMode.SYSTEM).isDark(systemDark = false))
    }

    @Test fun seedsOnlyWithoutDynamic() {
        assertFalse(Appearance(dynamic = true).seedsVisible)
        assertTrue(Appearance(dynamic = false).seedsVisible)
    }

    @Test fun unknownEnumFallsBack() {
        assertEquals(Seed.DUSK, enumOrDefault("DUSK", Seed.OCEAN))
        assertEquals(Seed.OCEAN, enumOrDefault("SUNSET", Seed.OCEAN))
        assertEquals(ThemeMode.SYSTEM, enumOrDefault(null, ThemeMode.SYSTEM))
    }

    @Test fun repositoryRoundTrip() = runTest {
        val dir = createTempDirectory().toFile()
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) {
            File(dir, "prefs.preferences_pb")
        }
        val repo = DataStoreAppearanceRepository(store)
        assertEquals(Appearance(), repo.appearance.first())

        repo.setThemeMode(ThemeMode.DARK)
        repo.setSeed(Seed.MEADOW)
        repo.setDynamic(false)
        assertEquals(Appearance(ThemeMode.DARK, Seed.MEADOW, dynamic = false), repo.appearance.first())
        dir.deleteRecursively()
    }
}
