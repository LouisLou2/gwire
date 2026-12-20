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
import dev.gwire.core.analysis.graph.HotspotAnalyzer
import dev.gwire.core.model.EdgeProvenance

class HotspotsCommand : SnapshotQueryCommand(name = "hotspots") {
    override fun help(context: Context): String =
        "Rank high fan-out hubs, transform bridges, and longest dependency chains."

    private val includeAnchors by option("--include-anchors", help = "Include empty-action lifecycle anchor tasks in Coupling Hubs")
        .flag(default = false)
    private val top by option("--top", help = "Maximum entries per hotspot section")
        .int()
        .default(10)
    private val jsonOutput by option("--json", help = "Emit JSON output")
        .flag(default = false)

    override fun run() {
        val (snapshot, _) = resolveSnapshot()
        val report = HotspotAnalyzer.analyze(snapshot, top = top, includeLifecycleAnchors = includeAnchors)

        if (jsonOutput) {
            println(CliSupport.encodeJson(report))
            return
        }

        terminal.println(cyan("Hotspots in ${report.rootProject} (top=${report.topLimit}):"))
        if (report.hiddenLifecycleAnchorHubs > 0) {
            terminal.println(
                gray("  (excluded ${report.hiddenLifecycleAnchorHubs} zero-action LIFECYCLE_ANCHOR tasks; pass --include-anchors to show)")
            )
        }
        terminal.println("")
        terminal.println(cyan("Top Coupling Hubs (${report.couplingHubs.size}):"))
        if (report.couplingHubs.isEmpty()) {
            terminal.println("  (none)")
        } else {
            for ((idx, hub) in report.couplingHubs.withIndex()) {
                terminal.println(
                    "  ${idx + 1}. ${hub.taskPath}  fanIn=${hub.fanIn} " +
                        "(crossModule=${hub.crossModuleFanIn})  out=${hub.fanOut}  ${gray("[${hub.module}]")}"
                )
            }
        }

        terminal.println("")
        terminal.println(cyan("Top TRANSFORM_BRIDGE Producers (${report.transformBridgeProducers.size}):"))
        if (report.transformBridgeProducers.isEmpty()) {
            terminal.println("  (none)")
        } else {
            for ((idx, producer) in report.transformBridgeProducers.withIndex()) {
                terminal.println(
                    "  ${idx + 1}. ${producer.taskPath}  ${GraphFormatters.formatProvenanceTag(EdgeProvenance.INFERRED)} " +
                        "bridges=${producer.transformBridgeFanIn}  " +
                        "consumerModules=${producer.consumerModules.size}  ${gray("[${producer.module}]")}"
                )
            }
        }

        terminal.println("")
        val chain = report.longestChain
        terminal.println(cyan("Longest Dependency Chain (${chain.hopCount} hops):"))
        if (chain.tasks.isEmpty()) {
            terminal.println("  (none)")
        } else {
            for ((idx, taskPath) in chain.tasks.withIndex()) {
                val prefix = if (idx == 0) "  " else "    -> "
                terminal.println("$prefix$taskPath")
            }
        }
    }
}
