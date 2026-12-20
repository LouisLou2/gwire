package dev.gwire.cli.commands.query

import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextColors.green
import dev.gwire.cli.commands.SnapshotQueryCommand
import dev.gwire.cli.render.CliSupport
import dev.gwire.cli.render.GraphFormatters
import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.graph.NodeExplainer
import dev.gwire.core.locator.SourceLocationStatus
import dev.gwire.core.locator.SourceLocator

class ExplainCommand : SnapshotQueryCommand(name = "explain") {
    override fun help(context: Context): String =
        "Explain a task's plugin attribution, role, and direct edges."

    private val task by argument(name = "task", help = "Task path to explain")
    private val allConfigs by option("--all-configs", help = "Show secondary/noise configurations alongside primary configs")
        .flag(default = false)
    private val allPlugins by option("--all-plugins", help = "Include Gradle built-in plugins in module plugin listing")
        .flag(default = false)
    private val jsonOutput by option("--json", help = "Emit JSON output")
        .flag(default = false)

    override fun run() {
        val (snapshot, _) = resolveSnapshot()
        val explanation = NodeExplainer.explain(GraphIndex.from(snapshot), task)

        if (jsonOutput) {
            println(CliSupport.encodeJson(explanation))
            if (explanation.node == null) throw ProgramResult(1)
            return
        }

        val node = explanation.node
            ?: CliSupport.printMissingTarget(
                terminal,
                "Task '$task' not found in snapshot (${snapshot.rootProject}).",
                explanation.suggestions
            )

        terminal.println(cyan("Task: ${node.path}"))
        terminal.println("  Module:    ${node.module}")
        terminal.println("  Type:      ${node.taskType}")
        val attr = explanation.pluginAttribution
        if (attr != null) {
            val detail = buildList {
                if (attr.matchedPlugin != null) add(attr.matchedPlugin)
                add(attr.reason)
            }.joinToString(" — ")
            terminal.println("  Owner:     ${attr.owner.displayName} ${gray("($detail)")}")
        }
        terminal.println("  Degrees:   in=${node.inDegree}, out=${node.outDegree}")
        terminal.println("  Task Role: ${node.taskRole.name}")
        if (explanation.isRequestedRoot) {
            terminal.println("  Role:      ${green("Requested Root Task")}")
        }
        if (explanation.moduleEntryRoots.isNotEmpty() || explanation.moduleExportedSurface.isNotEmpty()) {
            terminal.println(
                gray(
                    "  Module (${node.module}): entryRoots=${explanation.moduleEntryRoots.size}, " +
                        "exportedSurface=${explanation.moduleExportedSurface.size}"
                )
            )
        }

        val primaryPlugins = explanation.tieredPlugins.primary
        val builtinPlugins = explanation.tieredPlugins.gradleBuiltin
        if (explanation.modulePlugins.isNotEmpty()) {
            terminal.println("")
            terminal.println(
                gray("Module Plugins (${node.module}: ${primaryPlugins.size} primary, ${builtinPlugins.size} built-in):")
            )
            val pluginsToPrint = if (allPlugins) {
                primaryPlugins + builtinPlugins
            } else {
                primaryPlugins
            }
            pluginsToPrint.forEach { plugin ->
                terminal.println("  - ${plugin.className} ${gray("[${plugin.owner.displayName}]")}")
            }
            if (!allPlugins && builtinPlugins.isNotEmpty()) {
                terminal.println(gray("  (+${builtinPlugins.size} Gradle built-in plugins hidden; pass --all-plugins to show)"))
            }
        }

        terminal.println("")
        terminal.println(cyan("Incoming Dependents (${explanation.incomingEdges.size}):"))
        if (explanation.incomingEdges.isEmpty()) {
            terminal.println("  (none)")
        } else {
            for (step in explanation.incomingEdges) {
                terminal.println("  <- ${step.edge.from}  ${GraphFormatters.formatStepAnnotation(step, allConfigs)}")
            }
        }

        terminal.println("")
        terminal.println(cyan("Outgoing Dependencies (${explanation.outgoingEdges.size}):"))
        if (explanation.outgoingEdges.isEmpty()) {
            terminal.println("  (none)")
        } else {
            for (step in explanation.outgoingEdges) {
                terminal.println("  -> ${step.edge.to}  ${GraphFormatters.formatStepAnnotation(step, allConfigs)}")
            }
        }

        val directOutTargets = explanation.moduleEdgesOut
            .map { it.toModule }
            .distinct()
            .filter { it != node.module }
        if (directOutTargets.isNotEmpty()) {
            terminal.println("")
            terminal.println(cyan("Source Declarations (${node.module} -> dependencies):"))
            for (targetMod in directOutTargets.take(10)) {
                val loc = SourceLocator.locate(projectDir, node.module, targetMod, explanation.modulePlugins)
                val desc = when (loc.status) {
                    SourceLocationStatus.FOUND_DIRECT ->
                        "${loc.buildFilePath}:${loc.lineNumber}  ${gray(loc.snippet ?: "")}"
                    SourceLocationStatus.FOUND_IN_CONVENTION_PLUGIN ->
                        "[FOUND_IN_CONVENTION_PLUGIN] ${loc.buildFilePath}:${loc.lineNumber}  ${gray(loc.snippet ?: "")}"
                    SourceLocationStatus.DECLARED_VIA_CONVENTION_OR_EXTERNAL -> {
                        val conv = if (loc.conventionPlugins.isNotEmpty()) {
                            " via ${loc.conventionPlugins.joinToString(",")}"
                        } else {
                            ""
                        }
                        gray("${loc.buildFilePath}: [DECLARED_VIA_CONVENTION_OR_EXTERNAL$conv]")
                    }
                    SourceLocationStatus.BUILD_FILE_NOT_FOUND ->
                        gray("[BUILD_FILE_NOT_FOUND]")
                }
                terminal.println("  $targetMod -> $desc")
            }
        }
    }
}
