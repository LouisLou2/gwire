package dev.gwire.cli.commands.query

import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.yellow
import dev.gwire.cli.commands.SnapshotQueryCommand
import dev.gwire.cli.render.CliSupport
import dev.gwire.cli.render.GraphFormatters
import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.query.PathFinder

class PathCommand : SnapshotQueryCommand(name = "path") {
    override fun help(context: Context): String =
        "Find dependency paths between two tasks or modules."

    private val from by argument(name = "from", help = "Source task or module path")
    private val to by argument(name = "to", help = "Target task or module path")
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
        val index = GraphIndex.from(snapshot)
        val result = PathFinder.findPathBetween(index, from = from, to = to, all = all, maxPaths = maxPaths)

        if (jsonOutput) {
            println(CliSupport.encodeJson(result))
            if (!result.fromExists || !result.toExists) throw ProgramResult(1)
            return
        }

        if (!result.fromExists) {
            CliSupport.printMissingTarget(
                terminal,
                "Source '$from' not found as a task or module in snapshot (${snapshot.rootProject}).",
                result.fromSuggestions
            )
        }
        if (!result.toExists) {
            CliSupport.printMissingTarget(
                terminal,
                "Target '$to' not found as a task or module in snapshot (${snapshot.rootProject}).",
                result.toSuggestions
            )
        }

        if (dotOutput) {
            println(GraphFormatters.renderPathQueryDot(result))
            return
        }

        terminal.println(cyan("Path $from -> $to (${result.fromKind.name} -> ${result.toKind.name}):"))
        if (result.paths.isEmpty()) {
            terminal.println(yellow("  No causal path found between '$from' and '$to'."))
            return
        }

        GraphFormatters.printPaths(terminal, result.paths, result.modulePaths, showAllConfigs = allConfigs)
    }
}
