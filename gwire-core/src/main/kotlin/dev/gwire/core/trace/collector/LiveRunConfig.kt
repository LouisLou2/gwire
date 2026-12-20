package dev.gwire.core.trace.collector

import dev.gwire.core.trace.model.ConfigurationCacheOutcome
import dev.gwire.core.trace.model.ExecutionTrace
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path

data class LiveRunRequest(
    val projectDir: Path,
    val requestedTasks: List<String>,
    val gradleArguments: List<String> = emptyList(),
    val explicitSnapshotId: String? = null,
    val gradleVersionOverride: String? = null,
    val stdoutConsumer: ((String) -> Unit)? = null,
    val stderrConsumer: ((String) -> Unit)? = null,
    val persistTrace: Boolean = true
)

data class LiveRunResult(
    val trace: ExecutionTrace,
    val savedTraceFile: Path?,
    val exitCode: Int
)

/**
 * Line-buffered [OutputStream] tee that captures Configuration Cache lifecycle signals
 * emitted by Gradle while forwarding each complete line to [downstream].
 */
internal class ConfigurationCacheLineObserver(
    explicitDisabled: Boolean,
    private val downstream: ((String) -> Unit)?
) : OutputStream() {
    private val lineBuf = ByteArrayOutputStream()
    @Volatile
    var outcome: ConfigurationCacheOutcome =
        if (explicitDisabled) ConfigurationCacheOutcome.DISABLED else ConfigurationCacheOutcome.UNKNOWN
        private set

    @Volatile
    var detail: String? = null
        private set

    override fun write(b: Int) {
        if (b == '\n'.code) {
            flushLine()
        } else if (b != '\r'.code) {
            lineBuf.write(b)
        }
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        for (i in off until (off + len)) {
            write(b[i].toInt())
        }
    }

    override fun flush() {
        // Complete lines are flushed on newline or close.
    }

    override fun close() {
        flushLine()
        super.close()
    }

    private fun flushLine() {
        if (lineBuf.size() == 0) return
        val line = lineBuf.toString(Charsets.UTF_8)
        lineBuf.reset()
        inspectLine(line)
        downstream?.invoke(line)
    }

    private fun inspectLine(line: String) {
        val trimmed = line.trim()
        when {
            trimmed.contains("Reusing configuration cache.") -> {
                outcome = ConfigurationCacheOutcome.HIT
                detail = trimmed
            }
            trimmed.contains("Configuration cache entry stored.") ||
                trimmed.contains("Calculating task graph as no cached configuration is available") -> {
                if (outcome != ConfigurationCacheOutcome.HIT) {
                    outcome = ConfigurationCacheOutcome.MISS
                    detail = trimmed
                }
            }
            trimmed.contains("Configuration cache entry discarded") ||
                trimmed.contains("Configuration cache problems found") -> {
                outcome = ConfigurationCacheOutcome.DISABLED
                detail = trimmed
            }
        }
    }
}

internal object LiveRunSupport {
    fun rejectForbiddenTelemetryArguments(args: List<String>) {
        for (raw in args) {
            val arg = raw.trim()
            if (arg == "--init-script" || arg.startsWith("--init-script=") || arg == "-I" || arg.startsWith("-I")) {
                throw IllegalArgumentException(
                    "gwire run forbids --init-script / -I so Gradle Configuration Cache entries are never invalidated."
                )
            }
            if (arg == "--info" || arg == "-i") {
                throw IllegalArgumentException(
                    "gwire run forbids --info / -i because it mutates KSP2 kspConfig.logLevel and causes false cache misses."
                )
            }
        }
    }

    fun extractProjectProperties(args: List<String>): List<String> =
        args.map { it.trim() }.filter { it.startsWith("-P") }.sorted()

    fun readRootProjectName(projectDir: Path): String {
        val settingsFiles = listOf("settings.gradle.kts", "settings.gradle")
        for (name in settingsFiles) {
            val file = projectDir.resolve(name)
            if (Files.isRegularFile(file)) {
                val content = runCatching { Files.readString(file, Charsets.UTF_8) }.getOrNull().orEmpty()
                val match = ROOT_NAME_REGEX.find(content)
                if (match != null) return match.groupValues[1]
            }
        }
        return projectDir.fileName?.toString().orEmpty().ifBlank { "root" }
    }

    fun readWrapperGradleVersion(wrapperPropsFile: Path): String? {
        val content = runCatching { Files.readString(wrapperPropsFile, Charsets.UTF_8) }.getOrNull() ?: return null
        return GRADLE_DIST_VERSION_REGEX.find(content)?.groupValues?.getOrNull(1)
    }

    private val ROOT_NAME_REGEX = Regex("""rootProject\.name\s*=\s*["']([^"']+)["']""")
    private val GRADLE_DIST_VERSION_REGEX = Regex("""gradle-([0-9]+(?:\.[0-9]+)+)-""")
}
