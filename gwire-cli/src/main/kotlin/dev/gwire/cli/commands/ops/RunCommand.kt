package dev.gwire.cli.commands.ops

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.github.ajalt.mordant.rendering.TextColors.red
import com.github.ajalt.mordant.terminal.Terminal
import dev.gwire.cli.render.CliSupport
import dev.gwire.cli.render.RunJsonPayload
import dev.gwire.cli.render.TraceRenderers
import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.trace.CacheDoctorAnalyzer
import dev.gwire.core.analysis.trace.RuntimeCriticalPathAnalyzer
import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.trace.collector.LiveRunRequest
import dev.gwire.core.trace.collector.LiveTraceCollector
import java.nio.file.Path

/**
 * Executes real Gradle builds via Tooling API with ZERO `--init-script` and ZERO `--info`,
 * persisting a separate session trace and reporting runtime diagnostics.
 */
class RunCommand(
    private val collector: LiveTraceCollector = LiveTraceCollector()
) : CliktCommand(name = "run") {
    override fun help(context: Context): String =
        "Run Gradle without --init-script or --info and record a live execution trace."

    private val tasks by argument(name = "task", help = "Gradle task(s) to execute")
        .multiple(required = true)
    private val snapshotId by option("--snapshot", help = "Explicit cached snapshot hash to join against")
    private val offline by option("--offline", help = "Pass --offline to Gradle")
        .flag(default = false)
    private val rerunTasks by option("--rerun-tasks", help = "Pass --rerun-tasks to Gradle")
        .flag(default = false)
    private val projectProps by option("-P", "--project-prop", help = "Gradle project property (-Pkey=val)")
        .multiple()
    private val extraArgs by option("--arg", help = "Additional Gradle flag (must not be --init-script or --info)")
        .multiple()
    private val jsonOutput by option("--json", help = "Emit pure JSON on stdout (forwarding Gradle logs to stderr)")
        .flag(default = false)
    private val projectDir by option("--project", "-p", help = "Gradle project directory")
        .path(mustExist = true, canBeFile = false)
        .default(Path.of("").toAbsolutePath().normalize())

    private val terminal = Terminal()

    override fun run() {
        val gradleArgs = ArrayList<String>()
        if (offline) gradleArgs.add("--offline")
        if (rerunTasks) gradleArgs.add("--rerun-tasks")
        projectProps.forEach { prop ->
            val trimmed = prop.trim()
            if (trimmed.isNotEmpty()) {
                gradleArgs.add(if (trimmed.startsWith("-P")) trimmed else "-P$trimmed")
            }
        }
        extraArgs.forEach { arg ->
            val trimmed = arg.trim()
            if (trimmed.isNotEmpty()) gradleArgs.add(trimmed)
        }

        val outConsumer: (String) -> Unit = if (jsonOutput) {
            { line -> System.err.println(line) }
        } else {
            { line -> println(line) }
        }
        val errConsumer: (String) -> Unit = { line -> System.err.println(line) }

        if (jsonOutput) {
            System.err.println("[gwire run] Executing Gradle tasks: ${tasks.joinToString(" ")}")
        }

        val result = try {
            collector.run(
                LiveRunRequest(
                    projectDir = projectDir,
                    requestedTasks = tasks,
                    gradleArguments = gradleArgs,
                    explicitSnapshotId = snapshotId,
                    stdoutConsumer = outConsumer,
                    stderrConsumer = errConsumer,
                    persistTrace = true
                )
            )
        } catch (ex: Exception) {
            terminal.println(red("Error: ${ex.message}"), stderr = true)
            throw ProgramResult(1)
        }

        val cacheMgr = SnapshotCacheManager(projectDir = projectDir)
        val joinedIndex = result.trace.metadata.snapshotId
            ?.let { id -> runCatching { cacheMgr.loadCachedSnapshotById(id) }.getOrNull() }
            ?.let(GraphIndex::from)
        val criticalPath = RuntimeCriticalPathAnalyzer.analyze(result.trace, joinedIndex)
        val cacheDoctor = CacheDoctorAnalyzer.analyze(result.trace, joinedIndex)

        if (jsonOutput) {
            println(
                CliSupport.encodeJson(
                    RunJsonPayload(
                        exitCode = result.exitCode,
                        savedTraceFile = result.savedTraceFile?.toString(),
                        trace = result.trace,
                        criticalPath = criticalPath,
                        cacheDoctor = cacheDoctor
                    )
                )
            )
        } else {
            TraceRenderers.renderRunSummary(terminal, result, criticalPath, cacheDoctor)
        }

        if (result.exitCode != 0) {
            throw ProgramResult(result.exitCode)
        }
    }
}
