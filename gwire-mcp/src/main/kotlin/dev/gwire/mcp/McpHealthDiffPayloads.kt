package dev.gwire.mcp

import dev.gwire.core.analysis.diff.CiDiffReport
import dev.gwire.core.analysis.diff.DiffWarning
import dev.gwire.core.analysis.diff.VariantDiffReport
import dev.gwire.core.analysis.health.HealthReport
import dev.gwire.core.model.CURRENT_EXTRACTOR_VERSION
import dev.gwire.core.model.CURRENT_SCHEMA_VERSION
import dev.gwire.core.model.TaskGraphSnapshot
import dev.gwire.mcp.McpGraphPayloads.putBoundedSection
import dev.gwire.mcp.McpGraphPayloads.putStringListSection
import dev.gwire.mcp.McpGraphPayloads.strArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Token-frugal MCP payload builders for architecture health diagnostics and graph/variant diffs.
 */
internal object McpHealthDiffPayloads {
    fun buildHealthPayload(
        report: HealthReport,
        snapshot: TaskGraphSnapshot,
        limit: Int
    ): JsonObject = buildJsonObject {
        put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
        put("rootProject", report.rootProject)
        put("totalModules", report.totalModules)
        put("totalEvaluatedProjects", report.totalEvaluatedProjects)
        put("totalTasks", report.totalTasks)
        report.activeVariant?.let { put("activeVariant", it) }
        put("hiddenNonMainModulePairs", report.hiddenNonMainModulePairs)
        put("hiddenScopeCounts", buildJsonObject { report.hiddenScopeCounts.forEach { (k, v) -> put(k.name, v) } })
        putBoundedSection("moduleCycles", report.moduleCycles, limit) { cycle ->
            buildJsonObject {
                put("cycle", cycle.joinToString(" -> "))
                put("edges", buildJsonArray {
                    cycle.indices.forEach { idx ->
                        val from = cycle[idx]
                        val to = cycle[(idx + 1) % cycle.size]
                        val configs = snapshot.moduleEdges
                            .filter { it.fromModule == from && it.toModule == to }
                            .map { "${it.configName}[${it.scope.name}]" }
                            .distinct().sorted().take(5)
                        add(buildJsonObject {
                            put("fromModule", from)
                            put("toModule", to)
                            put("configs", strArray(configs))
                        })
                    }
                })
            }
        }
        putBoundedSection("apiExposures", report.apiExposures, limit) { e ->
            buildJsonObject {
                put("fromModule", e.fromModule)
                put("toModule", e.toModule)
                put("apiConfigs", strArray(e.apiConfigs))
                put("downstreamConsumerCount", e.downstreamTransitiveConsumers.size)
                putStringListSection("downstreamConsumers", e.downstreamTransitiveConsumers, limit)
                put("transitiveTaskEdgeCount", e.transitiveTaskEdgeCount)
            }
        }
        putBoundedSection("blastRadiusFootprint", report.blastRadiusFootprint, limit) { item ->
            buildJsonObject {
                put("module", item.module)
                put("impactedModuleCount", item.impactedModuleCount)
                put("impactedModulePercent", item.impactedModulePercent)
                put("impactedTaskCount", item.impactedTaskCount)
                put("impactedTaskPercent", item.impactedTaskPercent)
                put("observedTaskCount", item.observedTaskCount)
                put("inferredTaskCount", item.inferredTaskCount)
            }
        }
        putBoundedSection("pluginFootprint", report.pluginFootprint, limit) { p ->
            buildJsonObject {
                put("displayName", p.displayName)
                put("owner", p.owner.displayName)
                put("isCompilerPlugin", p.isCompilerPlugin)
                put("moduleCount", p.moduleCount)
                put("taskCount", p.taskCount)
                putStringListSection("modules", p.modules, limit)
            }
        }
        val exp = report.explicitDependsSummary
        put(
            "explicitDependsSummary",
            buildJsonObject {
                put("totalCount", exp.totalCount)
                put("projectAuthoredCount", exp.projectAuthoredCount)
                put("thirdPartyCount", exp.thirdPartyCount)
                put("toolWiredCount", exp.toolWiredCount)
                putBoundedSection("entries", exp.entries, limit) { entry ->
                    buildJsonObject {
                        put("origin", entry.origin.name)
                        put("from", entry.step.edge.from)
                        put("to", entry.step.edge.to)
                        put("fromTaskType", entry.fromTaskType)
                        put("toTaskType", entry.toTaskType)
                    }
                }
            }
        )
        putBoundedSection("layerObservations", report.layerObservations, limit) { obs ->
            buildJsonObject {
                put("kind", obs.kind.name)
                put("fromModule", obs.fromModule)
                put("toModule", obs.toModule)
                put("primaryConfigs", strArray(obs.primaryConfigs))
                put("taskEdgeCount", obs.taskEdgeCount)
            }
        }
        put(
            "configurationAvoidance",
            report.configurationAvoidance?.let { ca ->
                buildJsonObject {
                    put("status", "AVAILABLE")
                    put("totalModules", ca.totalModules)
                    put("registeredTasks", ca.registeredTasks)
                    put("realizedBeforeGraph", ca.realizedBeforeGraph)
                    put("realizedAtWhenReady", ca.realizedAtWhenReady)
                    put("neededInGraph", ca.neededInGraph)
                    put("extraDuringGraphCalc", ca.extraDuringGraphCalc)
                    val topModules = ca.modules.sortedByDescending { it.extraDuringGraphCalc }
                    putBoundedSection("topModules", topModules, limit) { m ->
                        buildJsonObject {
                            put("module", m.module)
                            put("registeredTasks", m.registeredTasks)
                            put("realizedBeforeGraph", m.realizedBeforeGraph)
                            put("realizedAtWhenReady", m.realizedAtWhenReady)
                            put("neededInGraph", m.neededInGraph)
                            put("extraDuringGraphCalc", m.extraDuringGraphCalc)
                        }
                    }
                }
            } ?: buildJsonObject {
                put("status", "UNAVAILABLE")
                put("reason", "LEGACY_EXTRACTOR")
                put(
                    "detail",
                    "Re-run 'gwire snapshot' with extractorVersion >= $CURRENT_EXTRACTOR_VERSION " +
                        "(snapshot schemaVersion = $CURRENT_SCHEMA_VERSION) to capture configuration-avoidance telemetry."
                )
            }
        )
    }

    fun buildDiffPayload(report: CiDiffReport, limit: Int): JsonObject = buildJsonObject {
        put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
        put("mode", "snapshot")
        put("baselineLabel", report.baselineLabel)
        put("currentLabel", report.currentLabel)
        put("hasSignificantChanges", report.hasSignificantChanges)
        put("hasRegression", report.hasRegression)
        put("hasApiExposureRegression", report.hasApiExposureRegression)
        put("addedTaskCount", report.addedTaskCount)
        put("removedTaskCount", report.removedTaskCount)
        put("addedEdgeCount", report.addedEdgeCount)
        put("removedEdgeCount", report.removedEdgeCount)
        putWarnings(report.warnings, limit)
        val hd = report.healthDelta
        put(
            "healthDelta",
            buildJsonObject {
                putStringListSection("addedModuleCycles", hd.addedModuleCycles, limit)
                putStringListSection("removedModuleCycles", hd.removedModuleCycles, limit)
                putStringListSection("addedProjectAuthoredExplicitDepends", hd.addedProjectAuthoredExplicitDepends, limit)
                putStringListSection("addedApiExposures", hd.addedApiExposures, limit)
                hd.extraDuringGraphCalcDelta?.let { put("extraDuringGraphCalcDelta", it) }
            }
        )
        putStringListSection("addedModules", report.addedModules, limit)
        putStringListSection("removedModules", report.removedModules, limit)
        putStringListSection("addedModuleCouplings", report.addedModuleCouplings, limit)
        putStringListSection("removedModuleCouplings", report.removedModuleCouplings, limit)
        putBoundedSection("blastRadiusDeltas", report.blastRadiusDeltas, limit) { d ->
            buildJsonObject {
                put("module", d.module)
                put("moduleDelta", d.moduleDelta)
                put("taskDelta", d.taskDelta)
            }
        }
        put("cascadingEntryEdges", buildJsonObject {
            put("totalCount", report.totalCascadingEntryEdges)
            put("truncated", report.totalCascadingEntryEdges > limit || report.cascadingEntryEdges.size < report.totalCascadingEntryEdges)
            put("items", buildJsonArray {
                report.cascadingEntryEdges.take(limit).forEach { e ->
                    add(buildJsonObject {
                        put("from", e.from); put("to", e.to); put("type", e.type.name); put("provenance", e.provenance.name)
                    })
                }
            })
        })
    }

    fun buildVariantDiffPayload(report: VariantDiffReport, limit: Int): JsonObject = buildJsonObject {
        put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
        put("mode", "variant")
        put("rootProject", report.rootProject)
        put("baseVariantTasks", strArray(report.baseVariantTasks))
        put("targetVariantTasks", strArray(report.targetVariantTasks))
        put("isEmpty", report.isEmpty)
        put("sharedModuleCount", report.sharedModuleCount)
        put("sharedTaskCount", report.sharedTaskCount)
        putWarnings(report.warnings, limit)
        putStringListSection("baseOnlyModules", report.baseOnlyModules, limit)
        putStringListSection("targetOnlyModules", report.targetOnlyModules, limit)
        putBoundedSection("baseOnlyMainCouplings", report.baseOnlyMainCouplings, limit) { c ->
            buildJsonObject {
                put("fromModule", c.fromModule)
                put("toModule", c.toModule)
                put("configs", strArray(c.configs))
            }
        }
        putBoundedSection("targetOnlyMainCouplings", report.targetOnlyMainCouplings, limit) { c ->
            buildJsonObject {
                put("fromModule", c.fromModule)
                put("toModule", c.toModule)
                put("configs", strArray(c.configs))
            }
        }
        putStringListSection("baseOnlyTasks", report.baseOnlyTasks, limit)
        putStringListSection("targetOnlyTasks", report.targetOnlyTasks, limit)
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putWarnings(warnings: List<DiffWarning>, limit: Int) {
        putBoundedSection("warnings", warnings, limit) { w -> buildJsonObject { put("kind", w.kind.name); put("message", w.message) } }
    }
}
