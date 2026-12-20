package dev.gwire.cli.commands.query

import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.green
import com.github.ajalt.mordant.rendering.TextColors.yellow
import dev.gwire.cli.commands.SnapshotQueryCommand
import dev.gwire.cli.render.CliSupport
import dev.gwire.cli.render.GraphFormatters
import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.query.PathFinder

class WhyCommand : SnapshotQueryCommand(name = "why") {
    override fun help(context: Context): String =
        "Trace why a task or module is wired into the requested build root."

    private val task by argument(name = "task", help = "Target task path")
    private val all by option("--all", help = "Show multiple dependency paths")
        .flag(default = false)
    private val maxPaths by option("--max-paths", help = "Maximum number of paths when --all is set")
        .int()
        .default(5)
    private val allConfigs by option("--all-configs", help = "Show secondary/noise configurations alongside primary configs")
        .flag(default = false)
    private val jsonOutput by option("--json", help = "Emit JSON output")
        .flag(default = false)
    private val dotOutput by option("--dot", help = "Emit Graphviz DOT output")
        .flag(default = false)

    override fun run() {
        val (snapshot, _) = resolveSnapshot()
        val result = PathFinder.findPaths(GraphIndex.from(snapshot), task, all = all, maxPaths = maxPaths)

        if (jsonOutput) {
            println(CliSupport.encodeJson(result))
            if (!result.targetExists) throw ProgramResult(1)
            return
        }

        if (!result.targetExists) {
            CliSupport.printMissingTarget(
                terminal,
                "Task '$task' not found in snapshot (${snapshot.rootProject}).",
                result.suggestions
            )
        }

        if (dotOutput) {
            println(GraphFormatters.renderWhyDot(result))
            return
        }

        terminal.println(cyan("Why ${result.targetTask}?"))
        if (result.isRequestedRoot) {
            terminal.println(green("  * Explicitly requested as a root task."))
        }
        if (result.paths.isEmpty() && !result.isRequestedRoot) {
            terminal.println(yellow("  No causal path found from requested tasks ${snapshot.requestedTasks}."))
            return
        }

        GraphFormatters.printPaths(terminal, result.paths, result.modulePaths, showAllConfigs = allConfigs)
    }
}
