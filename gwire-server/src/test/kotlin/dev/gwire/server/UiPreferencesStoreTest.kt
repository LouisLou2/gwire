package dev.gwire.server

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class UiPreferencesStoreTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `returns default preferences when file is missing or corrupt`() {
        val prefsPath = tempDir.resolve("config/ui-prefs.json")
        val store = UiPreferencesStore(prefsPath)

        val defaults = store.load()
        assertEquals(UiTheme.SYSTEM, defaults.theme)
        assertEquals(100, defaults.fontScale)
        assertEquals(UiLanguage.EN, defaults.language)
        assertEquals(UiLayoutDirection.LR, defaults.layoutDirection)
        assertEquals(UiExternalNodeMode.STUBS, defaults.externalNodeMode)
        assertTrue(defaults.hideTransitiveEdges)
        assertEquals(400, defaults.inspectorWidth)
        assertFalse(defaults.sidebarCollapsed)

        Files.createDirectories(prefsPath.parent)
        Files.writeString(prefsPath, "{not valid json", Charsets.UTF_8)
        assertEquals(UiPreferences(), store.load())
    }

    @Test
    fun `saves typed enums atomically and decodes unrecognized strings leniently`() {
        val prefsPath = tempDir.resolve("nested/ui-prefs.json")
        val store = UiPreferencesStore(prefsPath)

        val saved = store.save(
            UiPreferences(
                theme = UiTheme.DARK,
                fontScale = 125,
                language = UiLanguage.ZH_CN,
                layoutDirection = UiLayoutDirection.TB,
                externalNodeMode = UiExternalNodeMode.ALL,
                hideTransitiveEdges = true,
                inspectorWidth = 520,
                sidebarCollapsed = true
            )
        )
        assertTrue(Files.isRegularFile(prefsPath))
        assertEquals(saved, store.load())

        val sanitized = store.decodeLenient(
            """
            {
              "theme": "neon",
              "fontScale": 999,
              "language": "fr",
              "layoutDirection": "DIAG",
              "externalNodeMode": "invalid",
              "hideTransitiveEdges": false,
              "inspectorWidth": 10000,
              "sidebarCollapsed": true
            }
            """.trimIndent()
        )
        assertEquals(UiTheme.SYSTEM, sanitized.theme)
        assertEquals(150, sanitized.fontScale)
        assertEquals(UiLanguage.EN, sanitized.language)
        assertEquals(UiLayoutDirection.LR, sanitized.layoutDirection)
        assertEquals(UiExternalNodeMode.STUBS, sanitized.externalNodeMode)
        assertFalse(sanitized.hideTransitiveEdges)
        assertEquals(2400, sanitized.inspectorWidth)
        assertEquals(260, sanitized.leftRailWidth)
        assertFalse(sanitized.leftRailCollapsed)
        assertTrue(sanitized.sidebarCollapsed)

        val v2 = store.decodeLenient(
            """
            {
              "inspectorWidth": 960,
              "leftRailWidth": 900,
              "leftRailCollapsed": true,
              "ideScheme": "vscode"
            }
            """.trimIndent()
        )
        assertEquals(960, v2.inspectorWidth)
        assertEquals(420, v2.leftRailWidth)
        assertTrue(v2.leftRailCollapsed)
    }
}
