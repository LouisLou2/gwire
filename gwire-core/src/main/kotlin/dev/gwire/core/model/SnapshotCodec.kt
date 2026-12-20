package dev.gwire.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Centralized JSON codec for [TaskGraphSnapshot] enforcing schema v1 validation on every read
 * while tolerating backward/forward additive optional fields via `ignoreUnknownKeys = true`.
 */
object SnapshotCodec {
    private val wireJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val prettyJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    /**
     * Decodes [jsonText] into a [TaskGraphSnapshot] after verifying `schemaVersion == CURRENT_SCHEMA_VERSION`.
     *
     * @throws UnsupportedSchemaException if `schemaVersion` is missing, non-numeric, or incompatible.
     */
    fun decode(jsonText: String): TaskGraphSnapshot {
        val rootObject = wireJson.parseToJsonElement(jsonText).jsonObject
        val schemaVersion = rootObject["schemaVersion"]?.jsonPrimitive?.intOrNull
        if (schemaVersion != CURRENT_SCHEMA_VERSION) {
            throw UnsupportedSchemaException(schemaVersion)
        }
        return wireJson.decodeFromJsonElement(TaskGraphSnapshot.serializer(), rootObject)
    }

    /**
     * Encodes [snapshot] deterministically with sorted nodes, edges, modulePlugins, and moduleEdges.
     */
    fun encode(snapshot: TaskGraphSnapshot, pretty: Boolean = false): String {
        val normalized = normalize(snapshot)
        val serializer = if (pretty) prettyJson else wireJson
        return serializer.encodeToString(normalized)
    }

    /**
     * Returns a copy of [snapshot] with all collections sorted according to the frozen v1 contract.
     */
    fun normalize(snapshot: TaskGraphSnapshot): TaskGraphSnapshot {
        val sortedPlugins = snapshot.modulePlugins
            .toSortedMap()
            .mapValues { (_, plugins) -> plugins.distinct().sorted() }

        val sortedModuleEdges = snapshot.moduleEdges
            .distinct()
            .sortedWith(compareBy({ it.fromModule }, { it.toModule }, { it.configName }))

        val sortedNodes = snapshot.nodes
            .sortedBy { it.path }

        val sortedEdges = snapshot.edges
            .sortedWith(compareBy({ it.from }, { it.to }, { it.type.name }, { it.configName ?: "" }))

        val sortedAvoidance = snapshot.configurationAvoidance?.let { summary ->
            summary.copy(modules = summary.modules.sortedBy { it.module })
        }

        return snapshot.copy(
            modulePlugins = sortedPlugins,
            moduleEdges = sortedModuleEdges,
            nodes = sortedNodes,
            edges = sortedEdges,
            configurationAvoidance = sortedAvoidance
        )
    }
}
