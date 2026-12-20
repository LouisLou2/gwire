package dev.gwire.cli.commands.query

import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.gray
import dev.gwire.cli.commands.SnapshotQueryCommand
import dev.gwire.cli.render.CliSupport
import dev.gwire.cli.render.GraphFormatters
import dev.gwire.core.analysis.graph.CouplingKind
import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.graph.ModuleAnalyzer
import dev.gwire.core.model.EdgeProvenance

class ModulesCommand : SnapshotQueryCommand(name = "modules") {
    override fun help(context: Context): String =
        "Summarize active modules and scoped cross-module couplings."

    private val allScopes by option("--all-scopes", help = "Include test, androidTest, and lint configuration scopes")
        .flag(default = false)
    private val allConfigs by option("--all-configs", help = "Show secondary/noise configurations alongside primary configs")
        .flag(default = false)
    private val jsonOutput by option("--json", help = "Emit JSON output")
        .flag(default = false)

    override fun run() {
        val (snapshot, _) = resolveSnapshot()
        val report = ModuleAnalyzer.analyze(GraphIndex.from(snapshot), includeAllScopes = allScopes)

        if (jsonOutput) {
            println(CliSupport.encodeJson(report))
            return
        }

        terminal.println(
            cyan("Modules in ${report.rootProject}: ${report.totalModules} modules, ${report.totalTasks} tasks")
        )
        if (report.hiddenNonMainModulePairs > 0 || report.hiddenScopeCounts.isNotEmpty()) {
            val breakdown = report.hiddenScopeCounts.entries.joinToString(", ") { "${it.key.name}=${it.value}" }
            terminal.println(
                gray(
                    "  (MAIN scope active; excluded ${report.hiddenNonMainModulePairs} non-MAIN-only module pairs " +
                        "and ${report.hiddenScopeCounts.values.sum()} raw edges [$breakdown]; pass --all-scopes to include)"
                )
            )
        }
        if (report.moduleCycles.isNotEmpty()) {
            terminal.println(cyan("Module Cycles (${report.moduleCycles.size}):"))
            for (cycle in report.moduleCycles) {
                terminal.println("  ${cycle.joinToString(" <-> ")}")
            }
        }
        terminal.println("")
        terminal.println(cyan("Module Summary:"))
        report.modules.forEach { mod ->
            val primaryCount = mod.tieredPlugins.primary.size
            val builtinCount = mod.tieredPlugins.gradleBuiltin.size
            val pluginSuffix = if (mod.plugins.isNotEmpty()) {
                gray(" plugins=${primaryCount} (+${builtinCount} built-in)")
            } else {
                ""
            }
            terminal.println(
                "  ${mod.module}  tasks=${mod.taskCount}  " +
                    "fanIn=${mod.fanInModules} (edges=${mod.taskFanIn})  " +
                    "fanOut=${mod.fanOutModules} (edges=${mod.taskFanOut})$pluginSuffix"
            )
        }

        terminal.println("")
        terminal.println(cyan("Cross-Module Couplings (${report.couplings.size}):"))
        if (report.couplings.isEmpty()) {
            terminal.println("  (none)")
        } else {
            report.couplings.forEach { coupling ->
                val counts = buildList {
                    if (coupling.observedEdgeCount > 0) {
                        add("${GraphFormatters.formatProvenanceTag(EdgeProvenance.OBSERVED)}=${coupling.observedEdgeCount}")
                    }
                    if (coupling.declaredEdgeCount > 0) {
                        add("${GraphFormatters.formatProvenanceTag(EdgeProvenance.DECLARED)}=${coupling.declaredEdgeCount}")
                    }
                    if (coupling.inferredEdgeCount > 0) {
                        add("${GraphFormatters.formatProvenanceTag(EdgeProvenance.INFERRED)}=${coupling.inferredEdgeCount}")
                    }
                }.joinToString(" ")
                val cfgSummary = GraphFormatters.formatConfigSummary(
                    primaryConfigs = coupling.primaryConfigs,
                    secondaryConfigs = coupling.secondaryConfigs,
                    allConfigs = coupling.configs,
                    showAllConfigs = allConfigs
                )
                val cfgText = when {
                    coupling.couplingKind == CouplingKind.TRANSITIVE && coupling.transitiveVia.isNotEmpty() ->
                        gray(" Transitive via ${coupling.transitiveVia.joinToString(" -> ")}")
                    cfgSummary != null -> gray(" configs=$cfgSummary")
                    else -> ""
                }
                val edgeMeta = if (counts.isNotEmpty()) "  $counts" else ""
                terminal.println(
                    "  ${coupling.fromModule} -> ${coupling.toModule}  " +
                        "taskEdges=${coupling.taskEdgeCount}$edgeMeta$cfgText"
                )
            }
        }
    }
}
