package dev.gwire.cli.commands

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.github.ajalt.mordant.terminal.Terminal
import dev.gwire.cli.render.CliSupport
import dev.gwire.core.model.TaskGraphSnapshot
import java.nio.file.Path

/**
 * Shared base command providing `--for`, `-s/--snapshot`, and `-p/--project` snapshot resolution
 * plus the shared Mordant [terminal] for query and utility commands.
 */
abstract class SnapshotQueryCommand(
    name: String,
    forHelp: String = "Root task for snapshot resolution",
    snapshotHelp: String = "Read from explicit snapshot JSON file"
) : CliktCommand(name = name) {
    protected val forRoot by option("--for", help = forHelp)
    protected val snapshotFile by option("-s", "--snapshot", help = snapshotHelp)
        .path(canBeDir = false)
    protected val projectDir by option("--project", "-p", help = "Gradle project directory")
        .path(mustExist = true, canBeFile = false)
        .default(Path.of("").toAbsolutePath().normalize())

    protected val terminal = Terminal()

    protected fun resolveSnapshot(): Pair<TaskGraphSnapshot, Path?> =
        CliSupport.resolveSnapshot(terminal, projectDir, snapshotFile, forRoot)
}
