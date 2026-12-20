package dev.gwire.mcp

import dev.gwire.core.analysis.trace.CacheDoctorReport
import dev.gwire.core.analysis.trace.RuntimeCriticalPathReport
import dev.gwire.core.trace.model.ExecutionTrace
import dev.gwire.core.trace.model.ProjectConfigSpan
import dev.gwire.core.trace.model.TaskExecutionSpan
import dev.gwire.core.trace.model.TraceCodec
import dev.gwire.core.trace.model.TransformExecutionSpan
import dev.gwire.mcp.McpGraphPayloads.putBoundedSection
import dev.gwire.mcp.McpGraphPayloads.putStringListSection
import dev.gwire.mcp.McpGraphPayloads.strArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Tool schemas and token-frugal bounded MCP payloads for live execution traces and `Cache Doctor`.
 */
internal object McpTracePayloads {
    fun toolDefinitions(): List<JsonObject> = listOf(
        McpToolRegistry.toolDef(
            tool = McpToolName.GWIRE_TRACE_SUMMARY,
            description = "Summarize the latest (or specified) live Gradle execution trace, outcome counts, slowest tasks, top transforms, project configuration spans, and Runtime Critical Path.",
            properties = buildJsonObject {
                put("traceId", McpToolRegistry.stringProp("Optional traceId from .gradle/gwire-cache/traces/; defaults to latest trace."))
                put("limit", McpToolRegistry.intProp("Maximum items per list (1..100, default 20)."))
            }
        ),
        McpToolRegistry.toolDef(
            tool = McpToolName.GWIRE_CACHE_DOCTOR,
            description = "Diagnose root cache-miss triggers (with bounded execution reasons and downstream tasks), reason groups, unattributed tasks, and non-incremental compiles for a recorded trace.",
            properties = buildJsonObject {
                put("traceId", McpToolRegistry.stringProp("Optional traceId from .gradle/gwire-cache/traces/; defaults to latest trace."))
                put("limit", McpToolRegistry.intProp("Maximum items per list (1..100, default 20)."))
            }
        )
    )

    fun unavailableNoTracePayload(): JsonObject = buildJsonObject {
        put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
        put("status", "UNAVAILABLE")
        put("reason", "NO_TRACE_RECORDED")
        put("hint", "Run 'gwire run <task> -p <projectDir>' (e.g. :app:assembleDebug or assemble) to capture a live execution trace.")
    }

    fun buildTraceSummaryPayload(
        trace: ExecutionTrace,
        criticalPath: RuntimeCriticalPathReport,
        limit: Int
    ): JsonObject {
        val m = trace.metadata
        val entry = TraceCodec.toListEntry(trace)
        val slowest = trace.tasks
            .sortedWith(compareByDescending<TaskExecutionSpan> { it.durationMs }.thenBy { it.taskPath })
        val topTransforms = trace.transforms
            .sortedWith(compareByDescending<TransformExecutionSpan> { it.durationMs }.thenBy { it.transformerName })
        val topConfigs = trace.projectConfigs
            .sortedWith(compareByDescending<ProjectConfigSpan> { it.durationMs }.thenBy { it.projectPath })

        return buildJsonObject {
            put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
            put("status", "AVAILABLE")
            put("traceId", m.traceId)
            m.snapshotId?.let { put("snapshotId", it) }
            put("snapshotMatchKind", m.snapshotMatchKind.name)
            put("rootProject", m.rootProject)
            put("recordedAt", m.recordedAt)
            put("requestedTasks", strArray(m.requestedTasks))
            put("wallClockMs", m.wallClockMs)
            put("configurationCache", m.configurationCache.name)
            put("succeeded", m.succeeded)
            m.failureSummary?.let { put("failureSummary", it) }
            put(
                "outcomes",
                buildJsonObject {
                    put("total", trace.tasks.size)
                    put("executed", entry.executedCount)
                    put("fromCache", entry.fromCacheCount)
                    put("upToDate", entry.upToDateCount)
                    put("noSource", entry.noSourceCount)
                    put("skipped", entry.skippedCount)
                    put("failed", entry.failedCount)
                }
            )
            put(
                "downloads",
                buildJsonObject {
                    put("count", trace.downloads.count)
                    put("totalBytes", trace.downloads.totalBytes)
                    put("totalDurationMs", trace.downloads.totalDurationMs)
                    put("failedCount", trace.downloads.failedCount)
                }
            )
            put("transformsCount", trace.transforms.size)
            putBoundedSection("slowestTasks", slowest, limit) { span ->
                buildJsonObject {
                    put("taskPath", span.taskPath)
                    put("modulePath", span.modulePath)
                    put("outcome", span.outcome.name)
                    put("durationMs", span.durationMs)
                    put("isIncremental", span.isIncremental)
                }
            }
            putBoundedSection("topTransforms", topTransforms, limit) { tr ->
                buildJsonObject {
                    put("transformerName", tr.transformerName)
                    put("subjectName", tr.subjectName)
                    put("durationMs", tr.durationMs)
                    put("succeeded", tr.succeeded)
                }
            }
            putBoundedSection("projectConfigurations", topConfigs, limit) { cfg ->
                buildJsonObject {
                    put("projectPath", cfg.projectPath)
                    put("durationMs", cfg.durationMs)
                    put("succeeded", cfg.succeeded)
                }
            }
            put(
                "runtimeCriticalPath",
                buildJsonObject {
                    put("status", criticalPath.status.name)
                    criticalPath.reason?.let { put("reason", it) }
                    criticalPath.criticalPathMs?.let { put("criticalPathMs", it) }
                    criticalPath.criticalPathSharePct?.let { put("criticalPathSharePct", it) }
                    put("totalTaskWorkMs", criticalPath.totalTaskWorkMs)
                    put("parallelismFactor", criticalPath.parallelismFactor)
                    putBoundedSection("nodes", criticalPath.nodes, limit) { n ->
                        buildJsonObject {
                            put("taskPath", n.taskPath)
                            put("outcome", n.outcome.name)
                            put("durationMs", n.durationMs)
                            put("cumulativeMs", n.cumulativeMs)
                        }
                    }
                }
            )
        }
    }

    fun buildCacheDoctorPayload(report: CacheDoctorReport, limit: Int): JsonObject = buildJsonObject {
        put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
        put("status", "AVAILABLE")
        put("traceId", report.traceId)
        put("joinStatus", report.joinStatus.name)
        put("configurationCache", report.configurationCache.name)
        put("succeeded", report.succeeded)
        put("wallClockMs", report.wallClockMs)
        put("totalExecutedWorkMs", report.totalExecutedWorkMs)
        put("sharedDownstreamTasks", report.sharedDownstreamTasks)
        putStringListSection("unmatchedTraceTasks", report.unmatchedTraceTasks, limit)
        put(
            "outcomes",
            buildJsonObject {
                put("total", report.totalTaskCount)
                put("executed", report.executedCount)
                put("fromCache", report.fromCacheCount)
                put("upToDate", report.upToDateCount)
                put("noSource", report.noSourceCount)
                put("skipped", report.skippedCount)
                put("failed", report.failedCount)
            }
        )
        putBoundedSection("rootCauses", report.rootCauses, limit) { r ->
            buildJsonObject {
                put("taskPath", r.taskPath)
                put("modulePath", r.modulePath)
                put("selfDurationMs", r.selfDurationMs)
                put("cascadingWorkMs", r.cascadingWorkMs)
                put("cascadingWallSpanMs", r.cascadingWallSpanMs)
                put("downstreamTaskCount", r.downstreamTaskCount)
                put("exclusiveDownstreamTaskCount", r.exclusiveDownstreamTaskCount)
                put("sharedDownstreamTaskCount", r.sharedDownstreamTaskCount)
                put("isIncremental", r.isIncremental)
                put("primaryReasonKind", r.primaryReasonKind.name)
                put("primaryReasonKey", r.primaryReasonKey)
                putStringListSection("executionReasons", r.executionReasons, minOf(limit, 10))
                putStringListSection("sampleDownstreamTasks", r.sampleDownstreamTasks, minOf(limit, 10))
            }
        }
        putBoundedSection("unattributedExecuted", report.unattributedExecuted, limit) { u ->
            buildJsonObject {
                put("taskPath", u.taskPath)
                put("modulePath", u.modulePath)
                put("outcome", u.outcome.name)
                put("durationMs", u.durationMs)
                putStringListSection("executionReasons", u.executionReasons, minOf(limit, 5))
            }
        }
        putBoundedSection("reasonGroups", report.reasonGroups, limit) { g ->
            buildJsonObject {
                put("kind", g.kind.name)
                put("propertyKey", g.propertyKey)
                put("taskCount", g.taskCount)
                put("totalWorkMs", g.totalWorkMs)
                put("sampleDetail", g.sampleDetail)
            }
        }
        putBoundedSection("nonIncrementalCompiles", report.nonIncrementalCompiles, limit) { c ->
            buildJsonObject {
                put("taskPath", c.taskPath)
                put("durationMs", c.durationMs)
                put("classification", c.classification.name)
            }
        }
    }
}
