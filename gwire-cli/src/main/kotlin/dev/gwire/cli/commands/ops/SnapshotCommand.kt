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
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.green
import com.github.ajalt.mordant.rendering.TextColors.red
import com.github.ajalt.mordant.rendering.TextColors.yellow
import com.github.ajalt.mordant.terminal.Terminal
import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.collector.GradleDaemonClient
import dev.gwire.core.model.SnapshotCodec
import java.nio.file.Files
import java.nio.file.Path

class SnapshotCommand(
    private val candidateTaskProvider: (Path, Boolean) -> List<String> = { dir, offline ->
        GradleDaemonClient().listCandidateTasks(dir, offline = offline)
    },
    private val promptLine: (String) -> String? = { prompt ->
        val console = System.console()
        if (console != null) console.readLine(prompt) else null
    },
    private val cacheManagerFactory: (Path) -> SnapshotCacheManager = { dir ->
        SnapshotCacheManager(projectDir = dir)
    }
) : CliktCommand(name = "snapshot") {
    override fun help(context: Context): String =
        "Capture a static task-graph snapshot using Gradle --dry-run (zero compilation)."

    private val rootTasks by argument(
        name = "task",
        help = "Gradle task(s) to snapshot (omit to discover candidate build tasks)"
    ).multiple(required = false)
    private val refresh by option("--refresh", help = "Force re-extraction from Gradle daemon")
        .flag(default = false)
    private val offline by option("--offline", help = "Pass --offline to Gradle")
        .flag(default = false)
    private val projectProps by option("-P", "--project-prop", help = "Gradle project property (-Pkey=val)")
        .multiple()
    private val outputFile by option("-o", "--output", help = "Export snapshot JSON to file")
        .path(canBeDir = false)
    private val projectDir by option("--project", "-p", help = "Gradle project directory")
        .path(mustExist = true, canBeFile = false)
        .default(Path.of("").toAbsolutePath().normalize())

    private val terminal = Terminal()

    override fun run() {
        try {
            val resolvedTasks = if (rootTasks.isNotEmpty()) rootTasks else discoverOrPickTasks()
            val manager = cacheManagerFactory(projectDir)
            val resolution = manager.snapshot(
                requestedTasks = resolvedTasks,
                projectProperties = projectProps,
                refresh = refresh,
                offline = offline
            )

            if (outputFile != null) {
                val outAbs = outputFile!!.toAbsolutePath().normalize()
                outAbs.parent?.let { Files.createDirectories(it) }
                Files.writeString(outAbs, SnapshotCodec.encode(resolution.snapshot, pretty = true), Charsets.UTF_8)
                terminal.println(green("Exported snapshot to $outAbs"))
            }

            val statusLabel = if (resolution.cacheHit) green("CACHE HIT") else yellow("EXTRACTED")
            val snap = resolution.snapshot
            terminal.println(
                "$statusLabel  ${cyan(snap.rootProject)}  " +
                    "tasks=${snap.nodes.size}  edges=${snap.edges.size}  " +
                    "gradle=${snap.collector?.gradleVersion ?: "unknown"}"
            )
            terminal.println("Cache: ${resolution.cacheFile}")
        } catch (ex: ProgramResult) {
            throw ex
        } catch (ex: Exception) {
            terminal.println(red("Error: ${ex.message}"), stderr = true)
            throw ProgramResult(1)
        }
    }

    private fun discoverOrPickTasks(): List<String> {
        terminal.println("Discovering candidate Gradle build tasks in $projectDir...")
        val candidates = candidateTaskProvider(projectDir, offline)
        if (candidates.isEmpty()) {
            terminal.println(yellow("No common build entry tasks found. Specify a Gradle task explicitly, e.g.:"))
            terminal.println("  gwire snapshot :app:assembleDebug")
            terminal.println("  gwire snapshot jar")
            terminal.println("  gwire snapshot assemble")
            throw ProgramResult(1)
        }

        terminal.println(cyan("Candidate tasks (dry-run, zero compilation):"))
        candidates.forEachIndexed { idx, task ->
            terminal.println("  ${idx + 1}) $task")
        }

        val reply = promptLine("Select a task number to snapshot (Enter to cancel): ")?.trim()
        if (reply != null) {
            val index = reply.toIntOrNull()
            if (index != null && index in 1..candidates.size) {
                return listOf(candidates[index - 1])
            }
            if (reply.isNotEmpty()) {
                terminal.println(red("Invalid selection: $reply"), stderr = true)
            }
            throw ProgramResult(1)
        }

        terminal.println("Re-run with one of the tasks above, e.g.: gwire snapshot ${candidates.first()}")
        throw ProgramResult(1)
    }
}
