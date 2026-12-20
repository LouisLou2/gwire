package dev.gwire.cli.commands.ops

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextColors.green
import com.github.ajalt.mordant.rendering.TextColors.red
import com.github.ajalt.mordant.terminal.Terminal
import dev.gwire.server.GwireUiServer
import dev.gwire.core.cache.SnapshotCacheManager
import java.nio.file.Path
import java.util.concurrent.CountDownLatch

class UiCommand : CliktCommand(name = "ui") {
    override fun help(context: Context): String =
        "Launch the loopback-only offline web UI on 127.0.0.1."

    private val forRoot by option("--for", help = "Root task for snapshot resolution")
    private val port by option("--port", help = "Port on 127.0.0.1 (0 for ephemeral)")
        .int()
        .default(0)
    private val projectDir by option("--project", "-p", help = "Gradle project directory")
        .path(mustExist = true, canBeFile = false)
        .default(Path.of("").toAbsolutePath().normalize())

    private val terminal = Terminal()

    override fun run() {
        val manager = SnapshotCacheManager(projectDir = projectDir)
        val initialResolution = try {
            manager.resolveForQuery(forRootTask = forRoot)
        } catch (ex: Exception) {
            terminal.println(red("Error: ${ex.message}"), stderr = true)
            throw ProgramResult(1)
        }

        val server = GwireUiServer(
            cacheManager = manager,
            initialResolution = initialResolution,
            requestedPort = port
        )
        val stopLatch = CountDownLatch(1)
        val shutdownHook = Thread {
            server.stop()
            stopLatch.countDown()
        }
        Runtime.getRuntime().addShutdownHook(shutdownHook)

        server.start()
        val snap = initialResolution.snapshot
        terminal.println(cyan("gwire ui running offline at: ") + green(server.entryUrl))
        terminal.println(
            gray(
                "Project: ${snap.rootProject} | Tasks: ${snap.nodes.size} | Edges: ${snap.edges.size} | " +
                    "Roots: ${snap.requestedTasks.joinToString(", ")}"
            )
        )
        terminal.println(gray("Press Ctrl-C to stop."))

        try {
            stopLatch.await()
        } catch (_: InterruptedException) {
            server.stop()
        }
    }
}
