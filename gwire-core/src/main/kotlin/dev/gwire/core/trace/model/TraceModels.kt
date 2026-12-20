package dev.gwire.core.trace.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val CURRENT_TRACE_SCHEMA_VERSION = 1

@Serializable
enum class TaskOutcome {
    @SerialName("EXECUTED")
    EXECUTED,

    @SerialName("FROM_CACHE")
    FROM_CACHE,

    @SerialName("UP_TO_DATE")
    UP_TO_DATE,

    @SerialName("NO_SOURCE")
    NO_SOURCE,

    @SerialName("SKIPPED")
    SKIPPED,

    @SerialName("FAILED")
    FAILED
}

@Serializable
enum class ConfigurationCacheOutcome {
    @SerialName("HIT")
    HIT,

    @SerialName("MISS")
    MISS,

    @SerialName("DISABLED")
    DISABLED,

    @SerialName("UNKNOWN")
    UNKNOWN
}

@Serializable
enum class SnapshotMatchKind {
    @SerialName("EXPLICIT")
    EXPLICIT,

    @SerialName("LATEST_REQUEST_MATCH")
    LATEST_REQUEST_MATCH,

    @SerialName("NONE")
    NONE
}

@Serializable
data class TraceMetadata(
    val traceId: String,
    val snapshotId: String? = null,
    val snapshotMatchKind: SnapshotMatchKind = SnapshotMatchKind.NONE,
    val configHash: String? = null,
    val rootProject: String,
    val recordedAt: String,
    val requestedTasks: List<String>,
    val flags: List<String> = emptyList(),
    val wallClockMs: Long,
    val buildStartEpochMs: Long,
    val buildEndEpochMs: Long,
    val configurationCache: ConfigurationCacheOutcome,
    val configurationCacheDetail: String? = null,
    val gradleVersion: String? = null,
    val gitBranch: String? = null,
    val gitShortSha: String? = null,
    val succeeded: Boolean,
    val failureSummary: String? = null
)

@Serializable
data class TaskExecutionSpan(
    val taskPath: String,
    val modulePath: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val durationMs: Long,
    val outcome: TaskOutcome,
    val isIncremental: Boolean = false,
    val executionReasons: List<String> = emptyList(),
    val failureMessage: String? = null
)

@Serializable
data class TransformExecutionSpan(
    val transformerName: String,
    val subjectName: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val durationMs: Long,
    val succeeded: Boolean
)

@Serializable
data class ProjectConfigSpan(
    val projectPath: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val durationMs: Long,
    val succeeded: Boolean
)

@Serializable
data class DownloadSummary(
    val count: Int = 0,
    val totalBytes: Long = 0L,
    val totalDurationMs: Long = 0L,
    val failedCount: Int = 0
)

@Serializable
data class ExecutionTrace(
    val traceSchemaVersion: Int = CURRENT_TRACE_SCHEMA_VERSION,
    val metadata: TraceMetadata,
    val tasks: List<TaskExecutionSpan>,
    val transforms: List<TransformExecutionSpan> = emptyList(),
    val projectConfigs: List<ProjectConfigSpan> = emptyList(),
    val downloads: DownloadSummary = DownloadSummary()
)

@Serializable
data class TraceListEntry(
    val traceId: String,
    val snapshotId: String? = null,
    val snapshotMatchKind: SnapshotMatchKind = SnapshotMatchKind.NONE,
    val configHash: String? = null,
    val rootProject: String,
    val recordedAt: String,
    val requestedTasks: List<String>,
    val wallClockMs: Long,
    val configurationCache: ConfigurationCacheOutcome,
    val succeeded: Boolean,
    val executedCount: Int,
    val fromCacheCount: Int,
    val upToDateCount: Int,
    val noSourceCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val gitBranch: String? = null,
    val gitShortSha: String? = null
)

@Serializable
data class TraceIndex(
    val entries: List<TraceListEntry> = emptyList()
)
