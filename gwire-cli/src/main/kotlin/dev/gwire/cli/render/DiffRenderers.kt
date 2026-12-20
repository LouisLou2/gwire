package dev.gwire.cli.render

import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextColors.green
import com.github.ajalt.mordant.rendering.TextColors.red
import com.github.ajalt.mordant.rendering.TextColors.yellow
import com.github.ajalt.mordant.terminal.Terminal
import dev.gwire.core.analysis.diff.GraphDiff
import dev.gwire.core.analysis.diff.VariantDiffReport
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class DiffOutputFormat {
    @SerialName("text")
    TEXT,

    @SerialName("json")
    JSON,

    @SerialName("markdown")
    MARKDOWN
}

/**
 * Shared terminal renderers for [GraphDiff] and [VariantDiffReport] used by `gwire diff`.
 */
internal object DiffRenderers {
    fun renderGraphDiffText(terminal: Terminal, diff: GraphDiff) {
        if (diff.structuredWarnings.isNotEmpty()) {
            terminal.println(yellow("WARNING: Collector metadata mismatch or unknown provenance:"))
            diff.structuredWarnings.forEach { terminal.println(yellow("  ! ${it.message}")) }
            terminal.println("")
        }

        terminal.println(
            cyan("Diff: ${diff.baselineRootProject} -> ${diff.currentRootProject}  ") +
                "(+nodes=${diff.addedNodes.size}, -nodes=${diff.removedNodes.size}, " +
                "+edges=${diff.addedEdges.size}, -edges=${diff.removedEdges.size}, " +
                "+moduleEdges=${diff.addedModuleEdges.size}, -moduleEdges=${diff.removedModuleEdges.size})"
        )

        if (diff.isEmpty) {
            terminal.println(green("No structural differences."))
            return
        }

        if (diff.addedNodes.isNotEmpty()) {
            terminal.println("")
            terminal.println(green("Added Nodes (${diff.addedNodes.size}):"))
            diff.addedNodes.forEach { (path, module, taskType) ->
                terminal.println(green("  + $path [$module] ($taskType)"))
            }
        }
        if (diff.removedNodes.isNotEmpty()) {
            terminal.println("")
            terminal.println(red("Removed Nodes (${diff.removedNodes.size}):"))
            diff.removedNodes.forEach { (path, module, taskType) ->
                terminal.println(red("  - $path [$module] ($taskType)"))
            }
        }
        if (diff.addedEdges.isNotEmpty()) {
            terminal.println("")
            terminal.println(green("Added Edges (${diff.addedEdges.size}):"))
            diff.addedEdges.forEach { edge ->
                terminal.println("  ${green("+")} ${edge.from} -> ${edge.to}  ${GraphFormatters.formatEdgeAnnotation(edge)}")
            }
        }
        if (diff.removedEdges.isNotEmpty()) {
            terminal.println("")
            terminal.println(red("Removed Edges (${diff.removedEdges.size}):"))
            diff.removedEdges.forEach { edge ->
                terminal.println("  ${red("-")} ${edge.from} -> ${edge.to}  ${GraphFormatters.formatEdgeAnnotation(edge)}")
            }
        }
        if (diff.addedModuleEdges.isNotEmpty()) {
            terminal.println("")
            terminal.println(green("Added Module Edges (${diff.addedModuleEdges.size}):"))
            diff.addedModuleEdges.forEach { (fromModule, toModule, configName) ->
                terminal.println(green("  + $fromModule -> $toModule ($configName)"))
            }
        }
        if (diff.removedModuleEdges.isNotEmpty()) {
            terminal.println("")
            terminal.println(red("Removed Module Edges (${diff.removedModuleEdges.size}):"))
            diff.removedModuleEdges.forEach { (fromModule, toModule, configName) ->
                terminal.println(red("  - $fromModule -> $toModule ($configName)"))
            }
        }
    }

    fun renderVariantDiffText(terminal: Terminal, report: VariantDiffReport) {
        if (report.warnings.isNotEmpty()) {
            terminal.println(yellow("WARNING: Collector metadata mismatch or unknown provenance:"))
            report.warnings.forEach { w -> terminal.println(yellow("  ! [${w.kind.name}] ${w.message}")) }
            terminal.println("")
        }

        terminal.println(
            cyan("Variant Diff (${report.rootProject}): ") +
                "${report.baseVariantTasks.joinToString(" ")} vs ${report.targetVariantTasks.joinToString(" ")}"
        )
        terminal.println(
            gray(
                "  Modules: baseOnly=${report.baseOnlyModules.size}, targetOnly=${report.targetOnlyModules.size}, shared=${report.sharedModuleCount} | " +
                    "Tasks: baseOnly=${report.baseOnlyTasks.size}, targetOnly=${report.targetOnlyTasks.size}, shared=${report.sharedTaskCount}"
            )
        )

        if (report.isEmpty) {
            terminal.println(green("No structural differences between variants."))
            return
        }

        printSection(terminal, green("Base-Only Modules (${report.baseOnlyModules.size}):"), report.baseOnlyModules)
        printSection(terminal, yellow("Target-Only Modules (${report.targetOnlyModules.size}):"), report.targetOnlyModules)
        printSection(
            terminal,
            green("Base-Only MAIN Couplings (${report.baseOnlyMainCouplings.size}):"),
            report.baseOnlyMainCouplings.map { "${it.fromModule} -> ${it.toModule} (${it.configs.joinToString(", ")})" }
        )
        printSection(
            terminal,
            yellow("Target-Only MAIN Couplings (${report.targetOnlyMainCouplings.size}):"),
            report.targetOnlyMainCouplings.map { "${it.fromModule} -> ${it.toModule} (${it.configs.joinToString(", ")})" }
        )
    }

    private fun printSection(terminal: Terminal, header: String, items: List<String>) {
        if (items.isEmpty()) return
        terminal.println("")
        terminal.println(header)
        items.take(30).forEach { terminal.println("  - $it") }
        if (items.size > 30) {
            terminal.println(gray("  ... and ${items.size - 30} more"))
        }
    }
}
