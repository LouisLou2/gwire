package dev.gwire.mcp

import dev.gwire.core.analysis.graph.HotspotsReport
import dev.gwire.core.cache.CachedSnapshotMeta
import dev.gwire.core.trace.model.TraceListEntry
import dev.gwire.mcp.McpGraphPayloads.putBoundedSection
import dev.gwire.mcp.McpGraphPayloads.putStringListSection
import dev.gwire.mcp.McpGraphPayloads.strArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Tool schemas and bounded MCP payloads for snapshot/trace discovery and static hotspots.
 */
internal object McpDiscoveryPayloads {
    fun toolDefinitions(): List<JsonObject> = listOf(
        McpToolRegistry.toolDef(
            tool = McpToolName.GWIRE_LIST_SNAPSHOTS,
            description = "List cached static task-graph snapshots in .gradle/gwire-cache/ so agents can pick a snapshotId or baseline.",
            properties = buildJsonObject {
                put("limit", McpToolRegistry.intProp("Maximum snapshots to return (1..100, default 20)."))
            }
        ),
        McpToolRegistry.toolDef(
            tool = McpToolName.GWIRE_LIST_TRACES,
            description = "List recorded live execution traces in .gradle/gwire-cache/traces/, optionally filtered by snapshotId.",
            properties = buildJsonObject {
                put("snapshotId", McpToolRegistry.stringProp("Optional snapshot SHA-256 ID filter."))
                put("limit", McpToolRegistry.intProp("Maximum traces to return (1..100, default 20)."))
            }
        ),
        McpToolRegistry.toolDef(
            tool = McpToolName.GWIRE_HOTSPOTS,
            description = "List top static coupling hubs, top TRANSFORM_BRIDGE producers, and the Longest Dependency Chain (by hops, not runtime duration).",
            properties = buildJsonObject {
                put("includeAnchors", McpToolRegistry.boolProp("Include pure lifecycle anchor tasks (default false)."))
                put("snapshotId", McpToolRegistry.stringProp("Optional cached snapshot SHA-256 ID."))
                put("forRoot", McpToolRegistry.stringProp("Optional root task selector (e.g. ':app:assembleDemoDebug')."))
                put("limit", McpToolRegistry.intProp("Maximum items per list (1..100, default 20)."))
            }
        )
    )

    fun buildSnapshotsPayload(snapshots: List<CachedSnapshotMeta>, limit: Int): JsonObject = buildJsonObject {
        put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
        putBoundedSection("snapshots", snapshots, limit) { s ->
            buildJsonObject {
                put("id", s.id)
                put("rootProject", s.rootProject)
                put("requestedTasks", strArray(s.requestedTasks))
                s.generatedAt?.let { put("generatedAt", it) }
                s.gradleVersion?.let { put("gradleVersion", it) }
                s.extractorVersion?.let { put("extractorVersion", it) }
                s.hooksFired?.let { put("hooksFired", it) }
                s.gitBranch?.let { put("gitBranch", it) }
                s.gitShortSha?.let { put("gitShortSha", it) }
                put("nodeCount", s.nodeCount)
                put("edgeCount", s.edgeCount)
                put("hasConfigurationAvoidance", s.hasConfigurationAvoidance)
            }
        }
    }

    fun buildTracesPayload(traces: List<TraceListEntry>, limit: Int): JsonObject = buildJsonObject {
        put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
        putBoundedSection("traces", traces, limit) { tr ->
            buildJsonObject {
                put("traceId", tr.traceId)
                tr.snapshotId?.let { put("snapshotId", it) }
                put("snapshotMatchKind", tr.snapshotMatchKind.name)
                put("recordedAt", tr.recordedAt)
                put("requestedTasks", strArray(tr.requestedTasks))
                put("wallClockMs", tr.wallClockMs)
                put("configurationCache", tr.configurationCache.name)
                put("succeeded", tr.succeeded)
                put("executedCount", tr.executedCount)
                put("fromCacheCount", tr.fromCacheCount)
                put("upToDateCount", tr.upToDateCount)
                put("failedCount", tr.failedCount)
            }
        }
    }

    fun buildHotspotsPayload(report: HotspotsReport, limit: Int): JsonObject = buildJsonObject {
        put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
        put("hiddenLifecycleAnchorHubs", report.hiddenLifecycleAnchorHubs)
        putBoundedSection("couplingHubs", report.couplingHubs, limit) { h ->
            buildJsonObject {
                put("taskPath", h.taskPath)
                put("module", h.module)
                put("taskType", h.taskType)
                put("fanIn", h.fanIn)
                put("crossModuleFanIn", h.crossModuleFanIn)
                put("fanOut", h.fanOut)
            }
        }
        putBoundedSection("topTransformProducers", report.transformBridgeProducers, limit) { p ->
            buildJsonObject {
                put("taskPath", p.taskPath)
                put("module", p.module)
                put("inferredBridgeCount", p.transformBridgeFanIn)
                put("consumerModuleCount", p.consumerModules.size)
            }
        }
        put(
            "longestDependencyChain",
            buildJsonObject {
                put("metricKind", "STATIC_HOP_COUNT")
                put("hopCount", report.longestChain.hopCount)
                putStringListSection("tasks", report.longestChain.tasks, limit)
            }
        )
    }
}
