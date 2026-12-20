package dev.gwire.cli.commands.query

import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextColors.green
import com.github.ajalt.mordant.rendering.TextColors.yellow
import dev.gwire.cli.commands.SnapshotQueryCommand
import dev.gwire.cli.render.CliSupport
import dev.gwire.cli.render.GraphFormatters
import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.query.BlastGranularity
import dev.gwire.core.analysis.query.BlastRadiusAnalyzer
import dev.gwire.core.model.EdgeProvenance

class BlastRadiusCommand : SnapshotQueryCommand(name = "blast-radius") {
    override fun help(context: Context): String =
        "Compute downstream task or module blast radius for a target."

    private val target by argument(name = "task-or-module", help = "Task path or module path")
    private val granularity by option("--granularity", help = "Impact view granularity (task or module)")
        .choice("task" to BlastGranularity.TASK, "module" to BlastGranularity.MODULE)
    private val allConfigs by option("--all-configs", help = "Show secondary/noise configurations on module impact edges")
        .flag(default = false)
    private val jsonOutput by option("--json", help = "Emit JSON output")
        .flag(default = false)
    private val dotOutput by option("--dot", help = "Emit Graphviz DOT output")
        .flag(default = false)

    override fun run() {
        val (snapshot, _) = resolveSnapshot()
        val result = BlastRadiusAnalyzer.analyze(GraphIndex.from(snapshot), target, granularity = granularity)

        if (jsonOutput) {
            println(CliSupport.encodeJson(result))
            if (!result.targetExists) throw ProgramResult(1)
            return
        }

        if (!result.targetExists) {
            CliSupport.printMissingTarget(
                terminal,
                "Target '$target' not found as a task or module in snapshot (${snapshot.rootProject}).",
                result.suggestions
            )
        }

        if (dotOutput) {
            println(GraphFormatters.renderBlastRadiusDot(result))
            return
        }

        terminal.println(
            cyan("Blast Radius for ${result.target} (${result.targetKind.name}, granularity=${result.granularity.name.lowercase()}): ") +
                "impactedTasks=${result.totalImpactedTasks}  impactedModules=${result.impactedModules.size}"
        )
        terminal.println("  Seeds: ${result.seedTasks.size} tasks across ${result.seedModules.joinToString(", ")}")

        terminal.println("")
        terminal.println(cyan("Affected Root Tasks (${result.affectedRootTasks.size}):"))
        if (result.affectedRootTasks.isEmpty()) {
            terminal.println("  (none)")
        } else {
            for (rootTask in result.affectedRootTasks) {
                terminal.println("  * $rootTask")
            }
        }

        terminal.println("")
        terminal.println(cyan("Module Impact Summary (${result.moduleGraph.nodes.size} nodes, ${result.moduleGraph.edges.size} edges):"))
        result.moduleGraph.nodes.forEach { modNode ->
            val role = if (modNode.isSeed) " [SEED]" else ""
            terminal.println(
                "  - ${modNode.module}$role  impacted=${modNode.impactedTaskCount}/${modNode.totalModuleTasks} " +
                    gray("[obs=${modNode.observedTaskCount}, inf=${modNode.inferredTaskCount}]")
            )
        }
        if (result.moduleGraph.edges.isNotEmpty()) {
            result.moduleGraph.edges.forEach { edge ->
                val cfgSummary = GraphFormatters.formatConfigSummary(
                    primaryConfigs = edge.primaryConfigs,
                    secondaryConfigs = edge.secondaryConfigs,
                    allConfigs = edge.primaryConfigs + edge.secondaryConfigs,
                    showAllConfigs = allConfigs
                )
                val cfgSuffix = if (cfgSummary != null) "  configs=$cfgSummary" else ""
                terminal.println("    ${edge.fromModule} -> ${edge.toModule}  edges=${edge.taskEdgeCount}$cfgSuffix")
            }
        }

        terminal.println("")
        terminal.println(cyan("Impacted Modules (${result.impactedModules.size}):"))
        if (result.impactedModules.isEmpty()) {
            terminal.println("  (none)")
        } else {
            for (mod in result.impactedModules) {
                terminal.println("  - $mod")
            }
        }

        if (result.granularity == BlastGranularity.MODULE) {
            terminal.println("")
            terminal.println(
                gray(
                    "Impacted Task Counts: ${result.observedImpactedTasks.size} OBSERVED, " +
                        "${result.inferredImpactedTasks.size} INFERRED (pass --granularity task for full task list)"
                )
            )
            return
        }

        terminal.println("")
        terminal.println(green("Impacted Tasks via OBSERVED / DECLARED (${result.observedImpactedTasks.size}):"))
        if (result.observedImpactedTasks.isEmpty()) {
            terminal.println("  (none)")
        } else {
            for (taskPath in result.observedImpactedTasks) {
                terminal.println("  - $taskPath ${GraphFormatters.formatProvenanceTag(EdgeProvenance.OBSERVED)}")
            }
        }

        terminal.println("")
        terminal.println(yellow("Impacted Tasks via INFERRED (${result.inferredImpactedTasks.size}):"))
        if (result.inferredImpactedTasks.isEmpty()) {
            terminal.println(gray("  (none)"))
        } else {
            for (taskPath in result.inferredImpactedTasks) {
                terminal.println("  - $taskPath ${GraphFormatters.formatProvenanceTag(EdgeProvenance.INFERRED)}")
            }
        }
    }
}
