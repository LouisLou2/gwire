package dev.gwire.core.trace.model

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

class TraceCorruptException(
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause)

/**
 * Deterministic serialization, flag redaction, and safe identifier helpers for [ExecutionTrace].
 */
object TraceCodec {
    private val SAFE_TRACE_ID_REGEX = Regex("^[A-Za-z0-9_-]{8,128}$")
    private val SENSITIVE_KEY_REGEX = Regex(
        "(?i).*(password|passwd|secret|token|apikey|api_key|key|auth|credential).*"
    )
    private val TIMESTAMP_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC)

    val json: Json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        prettyPrint = false
    }

    fun isSafeTraceId(id: String): Boolean = SAFE_TRACE_ID_REGEX.matches(id)

    fun generateTraceId(instant: Instant = Instant.now()): String {
        val stamp = TIMESTAMP_FORMATTER.format(instant)
        val suffix = UUID.randomUUID().toString().replace("-", "").take(8)
        return "$stamp-$suffix"
    }

    fun sanitizeFlags(rawFlags: List<String>): List<String> {
        return rawFlags.map { raw ->
            val trimmed = raw.trim()
            if ((trimmed.startsWith("-P") || trimmed.startsWith("-D")) && trimmed.contains('=')) {
                val eqIdx = trimmed.indexOf('=')
                val key = trimmed.substring(2, eqIdx)
                if (SENSITIVE_KEY_REGEX.matches(key)) {
                    "${trimmed.substring(0, eqIdx)}=***"
                } else {
                    trimmed
                }
            } else {
                trimmed
            }
        }
    }

    fun normalize(trace: ExecutionTrace): ExecutionTrace {
        val cleanMeta = trace.metadata.copy(flags = sanitizeFlags(trace.metadata.flags))
        return trace.copy(
            metadata = cleanMeta,
            tasks = trace.tasks.sortedWith(
                compareBy({ it.startEpochMs }, { it.endEpochMs }, { it.taskPath })
            ),
            transforms = trace.transforms.sortedWith(
                compareBy(
                    { it.startEpochMs },
                    { it.endEpochMs },
                    { it.transformerName },
                    { it.subjectName }
                )
            ),
            projectConfigs = trace.projectConfigs.sortedWith(
                compareBy({ it.startEpochMs }, { it.endEpochMs }, { it.projectPath })
            )
        )
    }

    fun encode(trace: ExecutionTrace): String = json.encodeToString(normalize(trace))

    fun decode(raw: String): ExecutionTrace {
        val parsed = try {
            json.decodeFromString<ExecutionTrace>(raw)
        } catch (ex: SerializationException) {
            throw TraceCorruptException("Corrupt execution trace JSON: ${ex.message}", ex)
        } catch (ex: IllegalArgumentException) {
            throw TraceCorruptException("Invalid execution trace payload: ${ex.message}", ex)
        }
        if (parsed.traceSchemaVersion != CURRENT_TRACE_SCHEMA_VERSION) {
            throw TraceCorruptException(
                "Trace schema v${parsed.traceSchemaVersion} is unsupported (expected v$CURRENT_TRACE_SCHEMA_VERSION)."
            )
        }
        return normalize(parsed)
    }

    fun toListEntry(trace: ExecutionTrace): TraceListEntry {
        var executed = 0
        var fromCache = 0
        var upToDate = 0
        var noSource = 0
        var skipped = 0
        var failed = 0
        trace.tasks.forEach { span ->
            when (span.outcome) {
                TaskOutcome.EXECUTED -> executed++
                TaskOutcome.FROM_CACHE -> fromCache++
                TaskOutcome.UP_TO_DATE -> upToDate++
                TaskOutcome.NO_SOURCE -> noSource++
                TaskOutcome.SKIPPED -> skipped++
                TaskOutcome.FAILED -> failed++
            }
        }
        val m = trace.metadata
        return TraceListEntry(
            traceId = m.traceId,
            snapshotId = m.snapshotId,
            snapshotMatchKind = m.snapshotMatchKind,
            configHash = m.configHash,
            rootProject = m.rootProject,
            recordedAt = m.recordedAt,
            requestedTasks = m.requestedTasks,
            wallClockMs = m.wallClockMs,
            configurationCache = m.configurationCache,
            succeeded = m.succeeded,
            executedCount = executed,
            fromCacheCount = fromCache,
            upToDateCount = upToDate,
            noSourceCount = noSource,
            skippedCount = skipped,
            failedCount = failed,
            gitBranch = m.gitBranch,
            gitShortSha = m.gitShortSha
        )
    }
}
