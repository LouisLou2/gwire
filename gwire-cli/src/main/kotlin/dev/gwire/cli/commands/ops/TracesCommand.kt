package dev.gwire.cli.commands.ops

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.github.ajalt.mordant.terminal.Terminal
import dev.gwire.cli.render.CliSupport
import dev.gwire.cli.render.TraceRenderers
import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.trace.model.TraceIndex
import dev.gwire.core.trace.store.TraceStore
import java.nio.file.Path

/**
 * Lists cached live execution traces recorded under `.gradle/gwire-cache/traces/`.
 */
class TracesCommand : CliktCommand(name = "traces") {
    override fun help(context: Context): String =
        "List recorded live execution traces in the project cache."

    private val snapshotId by option("--snapshot", help = "Filter traces linked to snapshot hash")
    private val limit by option("--limit", help = "Maximum traces to list")
        .int()
        .default(20)
    private val jsonOutput by option("--json", help = "Emit JSON output")
        .flag(default = false)
    private val projectDir by option("--project", "-p", help = "Gradle project directory")
        .path(mustExist = true, canBeFile = false)
        .default(Path.of("").toAbsolutePath().normalize())

    private val terminal = Terminal()

    override fun run() {
        val store = TraceStore(SnapshotCacheManager(projectDir = projectDir))
        val entries = store.list(snapshotId = snapshotId, limit = limit.coerceAtLeast(0))
        if (jsonOutput) {
            println(CliSupport.encodeJson(TraceIndex(entries)))
        } else {
            TraceRenderers.renderTraceList(terminal, entries)
        }
    }
}
