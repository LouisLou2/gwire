package dev.gwire.cli.render

import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.mordant.rendering.TextColors.red
import com.github.ajalt.mordant.rendering.TextColors.yellow
import com.github.ajalt.mordant.terminal.Terminal
import dev.gwire.core.cache.CacheResolution
import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.model.SnapshotCodec
import dev.gwire.core.model.TaskGraphSnapshot
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

internal object CliSupport {
    val jsonPretty = Json {
        encodeDefaults = true
        prettyPrint = true
    }

    inline fun <reified T> encodeJson(value: T): String = jsonPretty.encodeToString(value)

    fun resolveSnapshot(
        terminal: Terminal,
        projectDir: Path,
        snapshotFile: Path?,
        forRoot: String?
    ): Pair<TaskGraphSnapshot, Path?> {
        return try {
            if (snapshotFile != null) {
                val absFile = snapshotFile.toAbsolutePath().normalize()
                if (!Files.isRegularFile(absFile)) {
                    terminal.println(red("Error: Snapshot file not found: $absFile"), stderr = true)
                    throw ProgramResult(1)
                }
                val snapshot = SnapshotCodec.decode(Files.readString(absFile, Charsets.UTF_8))
                snapshot to absFile
            } else {
                val manager = SnapshotCacheManager(projectDir = projectDir)
                val resolution: CacheResolution = manager.resolveForQuery(forRootTask = forRoot)
                resolution.snapshot to resolution.cacheFile
            }
        } catch (ex: ProgramResult) {
            throw ex
        } catch (ex: Exception) {
            terminal.println(red("Error: ${ex.message}"), stderr = true)
            throw ProgramResult(1)
        }
    }

    fun printMissingTarget(terminal: Terminal, message: String, suggestions: List<String>): Nothing {
        terminal.println(red(message), stderr = true)
        if (suggestions.isNotEmpty()) {
            terminal.println(yellow("Did you mean:"), stderr = true)
            for (suggestion in suggestions) {
                terminal.println("  $suggestion", stderr = true)
            }
        }
        throw ProgramResult(1)
    }
}
