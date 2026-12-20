package dev.gwire.cli.commands.query

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextColors.green
import com.github.ajalt.mordant.rendering.TextColors.yellow
import com.github.ajalt.mordant.terminal.Terminal
import dev.gwire.cli.render.CliSupport
import dev.gwire.core.cache.CachedSnapshotMeta
import dev.gwire.core.cache.SnapshotCacheManager
import kotlinx.serialization.Serializable
import java.nio.file.Path

@Serializable
private data class SnapshotsJsonPayload(val snapshots: List<CachedSnapshotMeta>)

/**
 * Lists cached static task-graph snapshots stored under `.gradle/gwire-cache/`.
 */
class SnapshotsCommand : CliktCommand(name = "snapshots") {
    override fun help(context: Context): String =
        "List cached static task-graph snapshots for a project."

    private val limit by option("--limit", help = "Maximum snapshots to list")
        .int()
        .default(20)
    private val jsonOutput by option("--json", help = "Emit JSON output")
        .flag(default = false)
    private val projectDir by option("--project", "-p", help = "Gradle project directory")
        .path(mustExist = true, canBeFile = false)
        .default(Path.of("").toAbsolutePath().normalize())

    private val terminal = Terminal()

    override fun run() {
        val manager = SnapshotCacheManager(projectDir = projectDir)
        val entries = manager.listCachedSnapshots().take(limit.coerceAtLeast(0))
        if (jsonOutput) {
            println(CliSupport.encodeJson(SnapshotsJsonPayload(entries)))
            return
        }
        if (entries.isEmpty()) {
            terminal.println(yellow("No cached snapshots found. Run 'gwire snapshot' to discover candidate tasks (or e.g. 'gwire snapshot :app:assembleDebug')."))
            return
        }
        terminal.println(cyan("Cached Snapshots (${entries.size}):"))
        entries.forEach { s ->
            val sha = s.gitShortSha?.let { "@$it" } ?: "-"
            val branch = s.gitBranch ?: "-"
            val hooks = when (s.hooksFired) {
                true -> green("hooks=ok")
                false -> yellow("hooks=missed")
                null -> gray("hooks=?")
            }
            val ca = if (s.hasConfigurationAvoidance) "ca=yes" else "ca=no"
            terminal.println(
                "  ${s.id.take(12)}  $branch$sha  tasks=${s.nodeCount} edges=${s.edgeCount}  " +
                    "$hooks  $ca  ext=${s.extractorVersion ?: "?"}  roots=${s.requestedTasks.joinToString(" ")}"
            )
            s.generatedAt?.let { terminal.println(gray("    captured=$it  id=${s.id}")) }
        }
    }
}
