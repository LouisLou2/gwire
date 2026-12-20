package dev.gwire.server

import dev.gwire.core.cache.writeStringAtomically
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.nio.file.Path

@Serializable
enum class UiTheme(val wireValue: String) {
    @SerialName("light")
    LIGHT("light"),

    @SerialName("dark")
    DARK("dark"),

    @SerialName("system")
    SYSTEM("system");

    companion object {
        fun fromWireOrNull(value: String?): UiTheme? = entries.firstOrNull { it.wireValue == value }
    }
}

@Serializable
enum class UiLanguage(val wireValue: String) {
    @SerialName("en")
    EN("en"),

    @SerialName("zh-CN")
    ZH_CN("zh-CN");

    companion object {
        fun fromWireOrNull(value: String?): UiLanguage? = entries.firstOrNull { it.wireValue == value }
    }
}

@Serializable
enum class UiLayoutDirection(val wireValue: String) {
    @SerialName("LR")
    LR("LR"),

    @SerialName("TB")
    TB("TB");

    companion object {
        fun fromWireOrNull(value: String?): UiLayoutDirection? = entries.firstOrNull { it.wireValue == value }
    }
}

@Serializable
enum class UiExternalNodeMode(val wireValue: String) {
    @SerialName("internal")
    INTERNAL("internal"),

    @SerialName("stubs")
    STUBS("stubs"),

    @SerialName("all")
    ALL("all");

    companion object {
        fun fromWireOrNull(value: String?): UiExternalNodeMode? = entries.firstOrNull { it.wireValue == value }
    }
}

@Serializable
enum class UiIdeScheme(val wireValue: String) {
    @SerialName("idea")
    IDEA("idea"),

    @SerialName("vscode")
    VSCODE("vscode");

    companion object {
        fun fromWireOrNull(value: String?): UiIdeScheme? = entries.firstOrNull { it.wireValue == value }
    }
}

@Serializable
data class UiPreferences(
    val theme: UiTheme = UiTheme.SYSTEM,
    val fontScale: Int = 100,
    val language: UiLanguage = UiLanguage.EN,
    val layoutDirection: UiLayoutDirection = UiLayoutDirection.LR,
    val externalNodeMode: UiExternalNodeMode = UiExternalNodeMode.STUBS,
    val hideTransitiveEdges: Boolean = true,
    val inspectorWidth: Int = 400,
    val sidebarCollapsed: Boolean = false,
    val leftRailWidth: Int = 260,
    val leftRailCollapsed: Boolean = false,
    val ideScheme: UiIdeScheme = UiIdeScheme.IDEA
)

/**
 * Persists `gwire ui` user preferences to `~/.config/gwire/ui-prefs.json` so settings
 * survive ephemeral localhost port restarts across sessions.
 */
class UiPreferencesStore(
    private val prefsFile: Path = defaultPrefsPath()
) {
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    fun load(): UiPreferences {
        if (!Files.isRegularFile(prefsFile)) {
            return UiPreferences()
        }
        return try {
            decodeLenient(Files.readString(prefsFile, Charsets.UTF_8))
        } catch (_: Exception) {
            UiPreferences()
        }
    }

    fun save(prefs: UiPreferences): UiPreferences {
        val clampedInspector = prefs.inspectorWidth.coerceIn(MIN_INSPECTOR_WIDTH, MAX_INSPECTOR_WIDTH)
        val sanitized = prefs.copy(
            fontScale = prefs.fontScale.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE),
            inspectorWidth = clampedInspector,
            leftRailWidth = prefs.leftRailWidth.coerceIn(MIN_LEFT_RAIL_WIDTH, MAX_LEFT_RAIL_WIDTH)
        )
        writeStringAtomically(prefsFile, json.encodeToString(sanitized), tempPrefix = ".ui-prefs-")
        return sanitized
    }

    /**
     * Parses a JSON object into typed [UiPreferences], falling back to per-field defaults on
     * unrecognized enum strings while throwing on malformed JSON objects.
     */
    fun decodeLenient(rawJson: String): UiPreferences {
        val obj: JsonObject = json.parseToJsonElement(rawJson).jsonObject
        val defaults = UiPreferences()
        val resolvedInspector = (obj["inspectorWidth"]?.jsonPrimitive?.intOrNull ?: defaults.inspectorWidth)
            .coerceIn(MIN_INSPECTOR_WIDTH, MAX_INSPECTOR_WIDTH)
        return UiPreferences(
            theme = UiTheme.fromWireOrNull(obj.stringField("theme")) ?: defaults.theme,
            fontScale = (obj["fontScale"]?.jsonPrimitive?.intOrNull ?: defaults.fontScale)
                .coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE),
            language = UiLanguage.fromWireOrNull(obj.stringField("language")) ?: defaults.language,
            layoutDirection = UiLayoutDirection.fromWireOrNull(obj.stringField("layoutDirection"))
                ?: defaults.layoutDirection,
            externalNodeMode = UiExternalNodeMode.fromWireOrNull(obj.stringField("externalNodeMode"))
                ?: defaults.externalNodeMode,
            hideTransitiveEdges = obj["hideTransitiveEdges"]?.jsonPrimitive?.booleanOrNull
                ?: defaults.hideTransitiveEdges,
            inspectorWidth = resolvedInspector,
            sidebarCollapsed = obj["sidebarCollapsed"]?.jsonPrimitive?.booleanOrNull
                ?: defaults.sidebarCollapsed,
            leftRailWidth = (obj["leftRailWidth"]?.jsonPrimitive?.intOrNull ?: defaults.leftRailWidth)
                .coerceIn(MIN_LEFT_RAIL_WIDTH, MAX_LEFT_RAIL_WIDTH),
            leftRailCollapsed = obj["leftRailCollapsed"]?.jsonPrimitive?.booleanOrNull
                ?: defaults.leftRailCollapsed,
            ideScheme = UiIdeScheme.fromWireOrNull(obj.stringField("ideScheme")) ?: defaults.ideScheme
        )
    }

    private fun JsonObject.stringField(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull

    companion object {
        const val MIN_FONT_SCALE = 80
        const val MAX_FONT_SCALE = 150
        const val MIN_INSPECTOR_WIDTH = 280
        const val MAX_INSPECTOR_WIDTH = 2400
        const val MIN_LEFT_RAIL_WIDTH = 220
        const val MAX_LEFT_RAIL_WIDTH = 420

        fun defaultPrefsPath(): Path {
            return Path.of(System.getProperty("user.home"), ".config", "gwire", "ui-prefs.json")
        }
    }
}
