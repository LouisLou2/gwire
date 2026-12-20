package dev.gwire.cli.render

import com.github.ajalt.mordant.rendering.TextColors.blue
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextColors.green
import com.github.ajalt.mordant.rendering.TextColors.yellow
import com.github.ajalt.mordant.terminal.Terminal
import dev.gwire.core.analysis.query.BlastRadiusResult
import dev.gwire.core.analysis.query.PathQueryResult
import dev.gwire.core.analysis.query.PathStep
import dev.gwire.core.analysis.query.ProjectedModulePath
import dev.gwire.core.analysis.query.WhyResult
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.GraphEdge

/**
 * Shared terminal provenance formatting, config partitioning display, and Graphviz DOT exporters.
 */
internal object GraphFormatters {
    fun formatProvenanceTag(provenance: EdgeProvenance): String {
        return when (provenance) {
            EdgeProvenance.OBSERVED -> green("[OBSERVED]")
            EdgeProvenance.DECLARED -> blue("[DECLARED]")
            EdgeProvenance.INFERRED -> yellow("[INFERRED]")
        }
    }

    fun formatConfigSummary(
        primaryConfigs: List<String>,
        secondaryConfigs: List<String>,
        allConfigs: List<String>,
        showAllConfigs: Boolean
    ): String? {
        if (!showAllConfigs && primaryConfigs.isNotEmpty()) {
            val extra = if (secondaryConfigs.isNotEmpty()) " (+${secondaryConfigs.size} more)" else ""
            return primaryConfigs.joinToString(",") + extra
        }
        if (allConfigs.isNotEmpty()) {
            return allConfigs.joinToString(",")
        }
        return null
    }

    fun formatEdgeAnnotation(edge: GraphEdge, moduleConfigs: List<String> = emptyList()): String {
        val parts = ArrayList<String>(4)
        parts.add(formatProvenanceTag(edge.provenance))
        parts.add(cyan(edge.type.name))
        if (edge.configName != null) {
            parts.add(gray("config=${edge.configName}"))
        } else if (edge.isCrossModule && moduleConfigs.isNotEmpty()) {
            parts.add(gray("module-configs=${moduleConfigs.joinToString(",")}"))
        }
        if (edge.isCrossModule) {
            parts.add(gray("[cross-module]"))
        }
        return parts.joinToString(" ")
    }

    fun formatStepAnnotation(step: PathStep, showAllConfigs: Boolean = false): String {
        val edge = step.edge
        if (edge.configName != null) {
            val base = formatEdgeAnnotation(edge, step.moduleConfigs)
            return step.couplingRelationNote?.let { "$base ${gray("($it)")}" } ?: base
        }
        val parts = ArrayList<String>(4)
        parts.add(formatProvenanceTag(edge.provenance))
        parts.add(cyan(edge.type.name))
        if (edge.isCrossModule) {
            val cfgSummary = formatConfigSummary(
                primaryConfigs = step.primaryConfigs,
                secondaryConfigs = step.secondaryConfigs,
                allConfigs = step.moduleConfigs,
                showAllConfigs = showAllConfigs
            )
            if (cfgSummary != null) {
                parts.add(gray("module-configs=$cfgSummary"))
            }
            parts.add(gray("[cross-module]"))
            step.couplingRelationNote?.let { note ->
                parts.add(gray("($note)"))
            }
        }
        return parts.joinToString(" ")
    }

    fun formatProjectedModulePath(path: ProjectedModulePath): String {
        return path.modules.joinToString(" -> ")
    }

    fun printPaths(
        terminal: Terminal,
        paths: List<List<PathStep>>,
        modulePaths: List<ProjectedModulePath>,
        showAllConfigs: Boolean
    ) {
        for ((index, path) in paths.withIndex()) {
            terminal.println("")
            val modPath = modulePaths.getOrNull(index)
            val modSummary = if (modPath != null && modPath.modules.size > 1) {
                "  [modules: ${formatProjectedModulePath(modPath)}]"
            } else {
                ""
            }
            terminal.println(gray("Path #${index + 1} (${path.size} hops):$modSummary"))
            if (path.isNotEmpty()) {
                terminal.println("  ${path.first().edge.from}")
            }
            for (step in path) {
                val meta = formatStepAnnotation(step, showAllConfigs = showAllConfigs)
                terminal.println("    --> ${step.edge.to}  $meta")
            }
        }
    }

    fun escapeDot(value: String): String {
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
    }

    fun renderWhyDot(result: WhyResult): String = renderPathsDot("gwire_why", result.paths)

    fun renderPathQueryDot(result: PathQueryResult): String = renderPathsDot("gwire_path", result.paths)

    private fun renderPathsDot(graphName: String, paths: List<List<PathStep>>): String {
        val sb = StringBuilder()
        sb.appendLine("digraph $graphName {")
        sb.appendLine("  rankdir=LR;")
        val seenEdges = HashSet<String>()
        for (path in paths) {
            path.forEach { step ->
                val edge = step.edge
                val extraConfigs = when {
                    edge.configName != null -> " (${edge.configName})"
                    step.primaryConfigs.isNotEmpty() -> " (${step.primaryConfigs.joinToString(",")})"
                    step.moduleConfigs.isNotEmpty() -> " (${step.moduleConfigs.joinToString(",")})"
                    else -> ""
                }
                appendDotEdge(sb, seenEdges, edge, extraConfigs)
            }
        }
        sb.appendLine("}")
        return sb.toString()
    }

    fun renderBlastRadiusDot(result: BlastRadiusResult): String {
        val sb = StringBuilder()
        sb.appendLine("digraph gwire_blast_radius {")
        sb.appendLine("  rankdir=LR;")
        for (seed in result.seedTasks) {
            sb.appendLine("  \"${escapeDot(seed)}\" [style=filled, fillcolor=\"#ffe0b2\"];")
        }
        val seenEdges = HashSet<String>()
        for (edge in result.impactEdges) {
            val extraConfigs = if (edge.configName != null) " (${edge.configName})" else ""
            appendDotEdge(sb, seenEdges, edge, extraConfigs)
        }
        sb.appendLine("}")
        return sb.toString()
    }

    private fun appendDotEdge(
        sb: StringBuilder,
        seenEdges: MutableSet<String>,
        edge: GraphEdge,
        configSuffix: String
    ) {
        val label = "[${edge.provenance.name}] ${edge.type.name}$configSuffix"
        val line = "  \"${escapeDot(edge.from)}\" -> \"${escapeDot(edge.to)}\" [label=\"${escapeDot(label)}\"];"
        if (seenEdges.add(line)) {
            sb.appendLine(line)
        }
    }
}
