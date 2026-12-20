package dev.gwire.mcp

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

@Serializable
enum class McpToolName(val wireName: String) {
    @SerialName("gwire_list_snapshots")
    GWIRE_LIST_SNAPSHOTS("gwire_list_snapshots"),

    @SerialName("gwire_list_traces")
    GWIRE_LIST_TRACES("gwire_list_traces"),

    @SerialName("gwire_hotspots")
    GWIRE_HOTSPOTS("gwire_hotspots"),

    @SerialName("gwire_modules")
    GWIRE_MODULES("gwire_modules"),

    @SerialName("gwire_why")
    GWIRE_WHY("gwire_why"),

    @SerialName("gwire_blast_radius")
    GWIRE_BLAST_RADIUS("gwire_blast_radius"),

    @SerialName("gwire_explain")
    GWIRE_EXPLAIN("gwire_explain"),

    @SerialName("gwire_source_location")
    GWIRE_SOURCE_LOCATION("gwire_source_location"),

    @SerialName("gwire_health")
    GWIRE_HEALTH("gwire_health"),

    @SerialName("gwire_diff")
    GWIRE_DIFF("gwire_diff"),

    @SerialName("gwire_trace_summary")
    GWIRE_TRACE_SUMMARY("gwire_trace_summary"),

    @SerialName("gwire_cache_doctor")
    GWIRE_CACHE_DOCTOR("gwire_cache_doctor");

    companion object {
        fun fromWireName(name: String): McpToolName? = entries.find { it.wireName == name }
    }
}

/**
 * JSON Schema registry and typed argument extractors for `gwire mcp` tools.
 */
internal object McpToolRegistry {
    const val DEFAULT_LIMIT = 20
    const val MIN_LIMIT = 1
    const val MAX_LIMIT = 100

    fun toolDefinitions(): JsonArray = buildJsonArray {
        McpDiscoveryPayloads.toolDefinitions().forEach { add(it) }
        add(
            toolDef(
                McpToolName.GWIRE_MODULES,
                "List active Gradle modules, MAIN-scope couplings (with hidden non-MAIN disclosure), and cycles.",
                withSnapshotSelectors(
                    "namespace" to stringProp("Optional module path prefix filter (e.g. ':core')."),
                    "includeAllScopes" to boolProp("Include test, androidTest, and lint scopes (default false)."),
                    "limit" to intProp("Maximum items per list (1..100, default 20).")
                )
            )
        )
        add(
            toolDef(
                McpToolName.GWIRE_WHY,
                "Find causal shortest or bounded paths from requested roots (or explicit from) to target, with projected module routes.",
                withSnapshotSelectors(
                    "target" to stringProp("Target task or module path."),
                    "from" to stringProp("Optional source task or module path; defaults to requested roots."),
                    "all" to boolProp("Return multiple bounded paths instead of single shortest path."),
                    "maxPaths" to intProp("Maximum paths to return when all=true (1..20, default 5).")
                ),
                required = listOf("target")
            )
        )
        add(
            toolDef(
                McpToolName.GWIRE_BLAST_RADIUS,
                "Compute downstream impacted modules, observed vs. inferred task counts, and affected requested roots.",
                withSnapshotSelectors(
                    "target" to stringProp("Upstream task or module path."),
                    "granularity" to stringProp("Impact granularity: 'module' or 'task'.", listOf("module", "task")),
                    "limit" to intProp("Maximum impacted entries per list (1..100, default 20).")
                ),
                required = listOf("target")
            )
        )
        add(
            toolDef(
                McpToolName.GWIRE_EXPLAIN,
                "Explain a task or module: taskRole, plugin attribution, entryRoots, exportedSurface, direct edges, and optional liveSpan.",
                withSnapshotSelectors(
                    "target" to stringProp("Task path (e.g. ':app:compileDemoDebugKotlin') or module path (e.g. ':core:data')."),
                    "limit" to intProp("Maximum edges/items per section (1..100, default 20).")
                ),
                required = listOf("target")
            )
        )
        add(
            toolDef(
                McpToolName.GWIRE_SOURCE_LOCATION,
                "Locate exact build.gradle(.kts) or convention-plugin (build-logic/) declaration lines for a module dependency.",
                withSnapshotSelectors(
                    "fromModule" to stringProp("Consumer module path (e.g. ':app')."),
                    "toModule" to stringProp("Dependency module path (e.g. ':core:data').")
                ),
                required = listOf("fromModule", "toModule")
            )
        )
        add(
            toolDef(
                McpToolName.GWIRE_HEALTH,
                "Static architecture diagnostics: module cycles, api exposures, WiringOrigin, dynamic plugin footprint, layer observations, and configuration avoidance.",
                withSnapshotSelectors(
                    "includeAllScopes" to boolProp("Include test/androidTest/lint scopes (default false)."),
                    "includeLayerObservations" to boolProp("Include opt-in architecture layer heuristics (default false)."),
                    "limit" to intProp("Maximum entries per diagnostic section (1..100, default 20).")
                )
            )
        )
        add(
            toolDef(
                McpToolName.GWIRE_DIFF,
                "Compare two cached snapshots or two build variants and return bounded diff summary, healthDelta, warnings, and cascading entry edges.",
                withSnapshotSelectors(
                    "baselineSnapshotId" to stringProp("Cached baseline snapshot SHA-256 hash ID from .gradle/gwire-cache/."),
                    "baseVariant" to stringProp("Base variant root task (e.g. ':app:assembleProdRelease') when comparing variants."),
                    "targetVariant" to stringProp("Target variant root task (e.g. ':app:assembleDemoDebug') when comparing variants."),
                    "limit" to intProp("Maximum diff items per list (1..100, default 20).")
                )
            )
        )
        McpTracePayloads.toolDefinitions().forEach { add(it) }
    }

    private fun withSnapshotSelectors(vararg entries: Pair<String, JsonObject>): JsonObject = buildJsonObject {
        entries.forEach { (k, v) -> put(k, v) }
        put("snapshotId", stringProp("Optional cached snapshot SHA-256 ID (from gwire_list_snapshots)."))
        put("forRoot", stringProp("Optional root task selector (e.g. ':app:assembleDemoDebug')."))
    }

    fun requireString(args: JsonObject, key: String): String {
        val el = args[key] ?: throw McpInvalidParamsException("Missing required parameter '$key'.")
        if (el !is JsonPrimitive || !el.isString || el.content.isBlank()) {
            throw McpInvalidParamsException("Parameter '$key' must be a non-empty string.")
        }
        return el.content
    }

    fun optionalString(args: JsonObject, key: String): String? {
        val el = args[key] ?: return null
        if (el !is JsonPrimitive || !el.isString) {
            throw McpInvalidParamsException("Parameter '$key' must be a string.")
        }
        return el.contentOrNull?.takeIf { it.isNotBlank() }
    }

    fun optionalBoolean(args: JsonObject, key: String, default: Boolean = false): Boolean {
        val el = args[key] ?: return default
        return (el as? JsonPrimitive)?.booleanOrNull
            ?: throw McpInvalidParamsException("Parameter '$key' must be a boolean.")
    }

    fun optionalBoundedInt(
        args: JsonObject,
        key: String,
        default: Int = DEFAULT_LIMIT,
        min: Int = MIN_LIMIT,
        max: Int = MAX_LIMIT
    ): Int {
        val el = args[key] ?: return default
        val raw = (el as? JsonPrimitive)?.intOrNull
            ?: throw McpInvalidParamsException("Parameter '$key' must be an integer.")
        return raw.coerceIn(min, max)
    }

    internal fun toolDef(
        tool: McpToolName,
        description: String,
        properties: JsonObject,
        required: List<String> = emptyList()
    ): JsonObject = buildJsonObject {
        put("name", tool.wireName)
        put("description", description)
        put(
            "inputSchema",
            buildJsonObject {
                put("type", "object")
                put("properties", properties)
                if (required.isNotEmpty()) {
                    put("required", buildJsonArray { required.forEach { add(JsonPrimitive(it)) } })
                }
                put("additionalProperties", false)
            }
        )
    }

    internal fun stringProp(desc: String, enumValues: List<String>? = null) = buildJsonObject {
        put("type", "string")
        put("description", desc)
        if (!enumValues.isNullOrEmpty()) {
            put("enum", buildJsonArray { enumValues.forEach { add(JsonPrimitive(it)) } })
        }
    }

    internal fun boolProp(desc: String) = buildJsonObject {
        put("type", "boolean")
        put("description", desc)
    }

    internal fun intProp(desc: String) = buildJsonObject {
        put("type", "integer")
        put("description", desc)
    }
}
