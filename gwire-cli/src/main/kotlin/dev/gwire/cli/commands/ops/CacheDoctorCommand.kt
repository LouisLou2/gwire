package dev.gwire.cli.commands.ops

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.github.ajalt.mordant.rendering.TextColors.red
import com.github.ajalt.mordant.terminal.Terminal
import dev.gwire.cli.render.CacheDoctorJsonPayload
import dev.gwire.cli.render.CliSupport
import dev.gwire.cli.render.TraceRenderers
import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.trace.CacheDoctorAnalyzer
import dev.gwire.core.analysis.trace.RuntimeCriticalPathAnalyzer
import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.trace.model.TraceCodec
import dev.gwire.core.trace.store.TraceStore
import java.nio.file.Path

/**
 * Diagnoses cache misses, cascading downstream work, and non-incremental compiles from recorded traces.
 */
class CacheDoctorCommand : CliktCommand(name = "cache-doctor") {
    override fun help(context: Context): String =
        "Attribute root cache misses and cascading rebuilds from a recorded trace."

    private val traceId by option("--trace", help = "Specific traceId to inspect (defaults to latest)")
    private val snapshotId by option("--snapshot", help = "Explicit cached snapshot hash to join against")
    private val top by option("--top", help = "Maximum root causes / groups to display")
        .int()
        .default(15)
    private val showAll by option("--all", help = "Show all root causes, groups, and non-incremental compiles")
        .flag(default = false)
    private val jsonOutput by option("--json", help = "Emit JSON output")
        .flag(default = false)
    private val projectDir by option("--project", "-p", help = "Gradle project directory")
        .path(mustExist = true, canBeFile = false)
        .default(Path.of("").toAbsolutePath().normalize())

    private val terminal = Terminal()

    override fun run() {
        val cacheMgr = SnapshotCacheManager(projectDir = projectDir)
        val store = TraceStore(cacheMgr)

        val trace = if (traceId != null) {
            if (!TraceCodec.isSafeTraceId(traceId!!)) {
                terminal.println(red("Error: Invalid traceId format: $traceId"), stderr = true)
                throw ProgramResult(1)
            }
            store.load(traceId!!)
        } else {
            store.latest(snapshotId = snapshotId) ?: store.latest()
        }

        if (trace == null) {
            if (jsonOutput) {
                println(CliSupport.encodeJson(CacheDoctorJsonPayload(status = "UNAVAILABLE", reason = "NO_TRACE_RECORDED")))
                return
            }
            terminal.println(red("No execution trace found. Run 'gwire run <task>' (e.g. :app:assembleDebug or assemble) first."), stderr = true)
            throw ProgramResult(1)
        }

        val targetSnapId = snapshotId ?: trace.metadata.snapshotId
        val joinedIndex = targetSnapId
            ?.let { id -> runCatching { cacheMgr.loadCachedSnapshotById(id) }.getOrNull() }
            ?.let(GraphIndex::from)

        val report = CacheDoctorAnalyzer.analyze(trace, joinedIndex)
        val criticalPath = RuntimeCriticalPathAnalyzer.analyze(trace, joinedIndex)

        if (jsonOutput) {
            println(
                CliSupport.encodeJson(
                    CacheDoctorJsonPayload(
                        status = "AVAILABLE",
                        criticalPath = criticalPath,
                        cacheDoctor = report
                    )
                )
            )
        } else {
            val effectiveLimit = if (showAll) Int.MAX_VALUE else top.coerceAtLeast(1)
            TraceRenderers.renderCacheDoctor(terminal, report, criticalPath, effectiveLimit)
        }
    }
}
