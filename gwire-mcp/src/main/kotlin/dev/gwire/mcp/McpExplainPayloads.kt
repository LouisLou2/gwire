package dev.gwire.mcp

import dev.gwire.mcp.McpGraphPayloads.encodeStep
import dev.gwire.mcp.McpGraphPayloads.putBoundedSection
import dev.gwire.mcp.McpGraphPayloads.putStringListSection
import dev.gwire.mcp.McpGraphPayloads.strArray
import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.graph.ModuleAnalyzer
import dev.gwire.core.analysis.graph.NodeExplanation
import dev.gwire.core.locator.SourceLocationResult
import dev.gwire.core.trace.model.TaskExecutionSpan
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Token-frugal, bounded MCP payload builders for `gwire_explain` and `gwire_source_location`.
 */
internal object McpExplainPayloads {
    fun buildExplainPayload(
        index: GraphIndex,
        target: String,
        taskExplanation: NodeExplanation,
        limit: Int,
        liveSpan: TaskExecutionSpan? = null,
        liveTraceId: String? = null
    ): JsonObject {
        val node = taskExplanation.node
        if (node != null) {
            return buildJsonObject {
                put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
                put("target", target)
                put("kind", "TASK")
                put("exists", true)
                put("module", node.module)
                put("taskType", node.taskType)
                put("taskRole", node.taskRole.name)
                put("isRequestedRoot", taskExplanation.isRequestedRoot)
                put("inDegree", node.inDegree)
                put("outDegree", node.outDegree)
                liveSpan?.let { span ->
                    put(
                        "liveSpan",
                        buildJsonObject {
                            liveTraceId?.let { put("traceId", it) }
                            put("outcome", span.outcome.name)
                            put("durationMs", span.durationMs)
                            put("isIncremental", span.isIncremental)
                        }
                    )
                }
                taskExplanation.pluginAttribution?.let { attr ->
                    put(
                        "pluginAttribution",
                        buildJsonObject {
                            put("owner", attr.owner.displayName)
                            attr.matchedPlugin?.let { put("matchedPlugin", it) }
                            put("reason", attr.reason)
                        }
                    )
                }
                putStringListSection("moduleEntryRoots", taskExplanation.moduleEntryRoots, limit)
                putStringListSection("moduleExportedSurface", taskExplanation.moduleExportedSurface, limit)
                putBoundedSection("incomingEdges", taskExplanation.incomingEdges, limit) { encodeStep(it) }
                putBoundedSection("outgoingEdges", taskExplanation.outgoingEdges, limit) { encodeStep(it) }
            }
        }

        val moduleSummary = ModuleAnalyzer.analyze(index).modules.find { it.module == target }
        if (moduleSummary != null) {
            return buildJsonObject {
                put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
                put("target", target)
                put("kind", "MODULE")
                put("exists", true)
                put("taskCount", moduleSummary.taskCount)
                put("fanInModules", moduleSummary.fanInModules)
                put("fanOutModules", moduleSummary.fanOutModules)
                putStringListSection("entryRoots", moduleSummary.entryRoots, limit)
                putStringListSection("exportedSurface", moduleSummary.exportedSurface, limit)
                putBoundedSection("primaryPlugins", moduleSummary.tieredPlugins.primary, limit) { p ->
                    buildJsonObject {
                        put("className", p.className)
                        put("owner", p.owner.displayName)
                    }
                }
                put("builtinPluginCount", moduleSummary.tieredPlugins.gradleBuiltin.size)
            }
        }

        return buildJsonObject {
            put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
            put("target", target)
            put("kind", "UNKNOWN")
            put("exists", false)
            put("suggestions", strArray((taskExplanation.suggestions + index.suggestEndpoints(target, 5)).distinct().take(10)))
        }
    }

    fun buildSourceLocationPayload(result: SourceLocationResult, limit: Int): JsonObject = buildJsonObject {
        put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
        put("fromModule", result.fromModule)
        put("toModule", result.toModule)
        put("status", result.status.name)
        result.buildFilePath?.let { put("buildFilePath", it) }
        result.lineNumber?.let { put("lineNumber", it) }
        result.snippet?.let { put("snippet", it) }
        put("conventionPlugins", strArray(result.conventionPlugins))
        putBoundedSection("matches", result.matches, limit) { m ->
            buildJsonObject {
                put("filePath", m.filePath)
                put("lineNumber", m.lineNumber)
                put("snippet", m.snippet)
                m.conventionPluginName?.let { put("conventionPluginName", it) }
            }
        }
    }
}
