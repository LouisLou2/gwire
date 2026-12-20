package dev.gwire.cli.commands.query

import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.gray
import dev.gwire.cli.commands.SnapshotQueryCommand
import dev.gwire.cli.render.CliSupport
import dev.gwire.cli.render.GraphFormatters
import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.health.HealthAnalyzer

class HealthCommand : SnapshotQueryCommand(name = "health") {
    override fun help(context: Context): String =
        "Report module cycles, api exposure, plugin footprint, and explicit wiring."

    private val allScopes by option("--all-scopes", help = "Include test, androidTest, and lint module dependency scopes")
        .flag(default = false)
    private val layerObservations by option("--layer-observations", help = "Include opt-in :core->:feature / :impl->:impl heuristics")
        .flag(default = false)
    private val top by option("--top", help = "Maximum entries per section in text output")
        .int()
        .default(15)
    private val showAll by option("--all", help = "Show all entries in text output without truncation")
        .flag(default = false)
    private val jsonOutput by option("--json", help = "Emit JSON output")
        .flag(default = false)

    override fun run() {
        val (snapshot, _) = resolveSnapshot()
        val report = HealthAnalyzer.analyze(
            index = GraphIndex.from(snapshot),
            includeAllScopes = allScopes,
            includeLayerObservations = layerObservations
        )

        if (jsonOutput) {
            println(CliSupport.encodeJson(report))
            return
        }

        terminal.println(
            cyan("Static Architecture Diagnostics for ${report.rootProject}: ") +
                "${report.totalModules} active modules (${report.totalEvaluatedProjects} evaluated projects), ${report.totalTasks} tasks"
        )
        if (report.hiddenNonMainModulePairs > 0 || report.hiddenScopeCounts.isNotEmpty()) {
            val breakdown = report.hiddenScopeCounts.entries.joinToString(", ") { "${it.key.name}=${it.value}" }
            terminal.println(
                gray(
                    "Scope disclosure: MAIN active; hidden ${report.hiddenNonMainModulePairs} non-MAIN-only pairs, " +
                        "${report.hiddenScopeCounts.values.sum()} raw edges [$breakdown]"
                )
            )
        }

        terminal.println("")
        terminal.println(cyan("1. API Exposure Candidates (${report.apiExposures.size}):"))
        if (report.apiExposures.isEmpty()) {
            terminal.println("  (none)")
        } else {
            report.apiExposures.forEach { entry ->
                terminal.println(
                    "  ${entry.fromModule} -> ${entry.toModule} [${entry.apiConfigs.joinToString(",")}]  " +
                        "downstreamConsumers=${entry.downstreamTransitiveConsumers.size}  " +
                        "transitiveTaskEdges=${entry.transitiveTaskEdgeCount}"
                )
            }
        }

        val limit = if (showAll) Int.MAX_VALUE else top.coerceAtLeast(1)

        terminal.println("")
        terminal.println(cyan("2. Blast Radius Footprint (Showing ${minOf(limit, report.blastRadiusFootprint.size)} of ${report.blastRadiusFootprint.size} active modules):"))
        report.blastRadiusFootprint.take(limit).forEach { item ->
            terminal.println(
                "  ${item.module}  impactedModules=${item.impactedModuleCount} (${item.impactedModulePercent}%)  " +
                    "impactedTasks=${item.impactedTaskCount} (${item.impactedTaskPercent}%)  " +
                    gray("[obs=${item.observedTaskCount}, inf=${item.inferredTaskCount}]")
            )
        }

        terminal.println("")
        terminal.println(cyan("3. Active-Module Plugin Footprint (${report.pluginFootprint.size} primary plugins across ${report.totalModules} active modules):"))
        report.pluginFootprint.take(limit).forEach { plugin ->
            val kindTag = if (plugin.isCompilerPlugin) " [compiler plugin — runs inside KotlinCompile]" else ""
            terminal.println(
                "  ${plugin.displayName} (${plugin.owner.displayName}): ${plugin.moduleCount} modules, ${plugin.taskCount} tasks$kindTag"
            )
        }

        val exp = report.explicitDependsSummary
        terminal.println("")
        terminal.println(
            cyan("4. Cross-Module EXPLICIT_DEPENDS (${exp.totalCount}: ") +
                "projectAuthored=${exp.projectAuthoredCount}, thirdParty=${exp.thirdPartyCount}, toolWired=${exp.toolWiredCount}):"
        )
        if (exp.entries.isEmpty()) {
            terminal.println("  (none)")
        } else {
            exp.entries.take(limit).forEach { entry ->
                terminal.println(
                    "  [${entry.origin.name}] ${entry.step.edge.from} -> ${entry.step.edge.to}  " +
                        GraphFormatters.formatStepAnnotation(entry.step)
                )
            }
        }

        terminal.println("")
        terminal.println(cyan("5. Module Cycles (${report.moduleCycles.size}):"))
        if (report.moduleCycles.isEmpty()) {
            terminal.println("  (none)")
        } else {
            for (cycle in report.moduleCycles) {
                terminal.println("  ${cycle.joinToString(" <-> ")}")
            }
        }

        report.configurationAvoidance?.let { ca ->
            terminal.println("")
            terminal.println(cyan("6. Configuration Avoidance Telemetry (${ca.totalModules} evaluated projects):"))
            terminal.println(
                "  registered=${ca.registeredTasks}  realizedBeforeGraph=${ca.realizedBeforeGraph}  " +
                    "realizedAtWhenReady=${ca.realizedAtWhenReady}  neededInGraph=${ca.neededInGraph}  " +
                    "extraDuringGraphCalc=${ca.extraDuringGraphCalc}"
            )
        }

        if (report.layerObservations.isNotEmpty()) {
            terminal.println("")
            terminal.println(cyan("7. Opt-in Layer Observations (${report.layerObservations.size}):"))
            report.layerObservations.forEach { obs ->
                val cfg = if (obs.primaryConfigs.isNotEmpty()) " (${obs.primaryConfigs.joinToString(",")})" else ""
                terminal.println("  [${obs.kind.name}] ${obs.fromModule} -> ${obs.toModule}  edges=${obs.taskEdgeCount}$cfg")
            }
        }
    }
}
