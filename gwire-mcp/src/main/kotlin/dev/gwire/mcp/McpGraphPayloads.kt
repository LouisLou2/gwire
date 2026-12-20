package dev.gwire.mcp

import dev.gwire.core.analysis.graph.ModulesReport
import dev.gwire.core.analysis.query.BlastRadiusResult
import dev.gwire.core.analysis.query.PathQueryResult
import dev.gwire.core.analysis.query.PathStep
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Token-frugal, bounded MCP payload builders for module topology, path, and blast-radius queries.
 */
internal object McpGraphPayloads {
    fun buildModulesPayload(report: ModulesReport, namespace: String?, limit: Int): JsonObject {
        val matchesNs: (String) -> Boolean = { mod ->
            namespace == null || mod == namespace || mod.startsWith("$namespace:")
        }
        val filteredModules = report.modules.filter { matchesNs(it.module) }
        val filteredCouplings = report.couplings.filter { matchesNs(it.fromModule) || matchesNs(it.toModule) }

        return buildJsonObject {
            put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
            put("rootProject", report.rootProject)
            report.activeVariant?.let { put("activeVariant", it) }
            put("totalModules", report.totalModules)
            put("totalTasks", report.totalTasks)
            put("hiddenNonMainModulePairs", report.hiddenNonMainModulePairs)
            put("hiddenScopeCounts", buildJsonObject { report.hiddenScopeCounts.forEach { (k, v) -> put(k.name, v) } })
            putStringListSection("moduleCycles", report.moduleCycles.map { it.joinToString(" -> ") }, limit)
            putBoundedSection("modules", filteredModules, limit) { mod ->
                buildJsonObject {
                    put("module", mod.module)
                    put("taskCount", mod.taskCount)
                    put("fanInModules", mod.fanInModules)
                    put("fanOutModules", mod.fanOutModules)
                    put("entryRootCount", mod.entryRoots.size)
                    put("exportedSurfaceCount", mod.exportedSurface.size)
                    put(
                        "primaryPlugins",
                        buildJsonArray { mod.tieredPlugins.primary.take(6).forEach { add(JsonPrimitive(it.className)) } }
                    )
                }
            }
            putBoundedSection("couplings", filteredCouplings, limit) { c ->
                buildJsonObject {
                    put("fromModule", c.fromModule)
                    put("toModule", c.toModule)
                    put("kind", c.couplingKind.name.lowercase())
                    put("taskEdgeCount", c.taskEdgeCount)
                    put("observed", c.observedEdgeCount)
                    put("declared", c.declaredEdgeCount)
                    put("inferred", c.inferredEdgeCount)
                    put("primaryConfigs", strArray(c.primaryConfigs))
                    if (c.transitiveVia.isNotEmpty()) put("transitiveVia", strArray(c.transitiveVia))
                }
            }
        }
    }

    fun buildWhyPayload(result: PathQueryResult, limit: Int): JsonObject = buildJsonObject {
        put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
        result.from?.let { put("from", it) }
        put("to", result.to)
        put("fromKind", result.fromKind.name)
        put("toKind", result.toKind.name)
        put("fromExists", result.fromExists)
        put("toExists", result.toExists)
        put("suggestions", strArray((result.fromSuggestions + result.toSuggestions).distinct().take(10)))
        putBoundedSection("modulePaths", result.modulePaths, limit) { mp ->
            buildJsonObject {
                put("modules", strArray(mp.modules))
                put(
                    "hops",
                    buildJsonArray {
                        mp.hops.take(limit).forEach { h ->
                            add(
                                buildJsonObject {
                                    put("fromModule", h.fromModule)
                                    put("toModule", h.toModule)
                                    put("edgeType", h.edgeType.name)
                                    put("provenance", h.provenance.name)
                                    put("primaryConfigs", strArray(h.primaryConfigs))
                                }
                            )
                        }
                    }
                )
            }
        }
        putBoundedSection("paths", result.paths, limit) { path ->
            buildJsonObject {
                put("hopCount", path.size)
                put("truncatedSteps", path.size > limit)
                put("steps", buildJsonArray { path.take(limit).forEach { add(encodeStep(it)) } })
            }
        }
    }

    fun buildBlastPayload(result: BlastRadiusResult, limit: Int): JsonObject = buildJsonObject {
        put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
        put("target", result.target)
        put("targetKind", result.targetKind.name)
        put("granularity", result.granularity.name.lowercase())
        put("targetExists", result.targetExists)
        put("seedModules", strArray(result.seedModules))
        put("observedImpactedTaskCount", result.observedImpactedTasks.size)
        put("inferredImpactedTaskCount", result.inferredImpactedTasks.size)
        put("totalImpactedTaskCount", result.totalImpactedTasks)
        putStringListSection("affectedRootTasks", result.affectedRootTasks, limit)
        putStringListSection("impactedModules", result.impactedModules, limit)
        putStringListSection("observedTasksSample", result.observedImpactedTasks, limit)
        putStringListSection("inferredTasksSample", result.inferredImpactedTasks, limit)
        putBoundedSection("moduleEdges", result.moduleGraph.edges, limit) { e ->
            buildJsonObject {
                put("fromModule", e.fromModule)
                put("toModule", e.toModule)
                put("taskEdgeCount", e.taskEdgeCount)
                put("observedEdgeCount", e.observedEdgeCount)
                put("inferredEdgeCount", e.inferredEdgeCount)
                put("primaryConfigs", strArray(e.primaryConfigs))
            }
        }
        if (result.suggestions.isNotEmpty()) put("suggestions", strArray(result.suggestions.take(10)))
    }

    internal fun encodeStep(step: PathStep): JsonObject = buildJsonObject {
        put("from", step.edge.from)
        put("to", step.edge.to)
        put("type", step.edge.type.name)
        put("provenance", step.edge.provenance.name)
        put("primaryConfigs", strArray(step.primaryConfigs))
    }

    internal fun strArray(items: Collection<String>): JsonArray = buildJsonArray {
        items.forEach { add(JsonPrimitive(it)) }
    }

    internal fun JsonObjectBuilder.putStringListSection(
        key: String,
        items: List<String>,
        limit: Int
    ) {
        putBoundedSection(key, items, limit) { JsonPrimitive(it) }
    }

    internal inline fun <T> JsonObjectBuilder.putBoundedSection(
        key: String,
        items: List<T>,
        limit: Int,
        crossinline encode: (T) -> JsonElement
    ) {
        put(
            key,
            buildJsonObject {
                put("totalCount", items.size)
                put("truncated", items.size > limit)
                put("items", buildJsonArray { items.take(limit).forEach { add(encode(it)) } })
            }
        )
    }
}
