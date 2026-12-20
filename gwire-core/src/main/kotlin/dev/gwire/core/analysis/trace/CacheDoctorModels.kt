package dev.gwire.core.analysis.trace

import dev.gwire.core.trace.model.ConfigurationCacheOutcome
import dev.gwire.core.trace.model.TaskOutcome
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class CacheMissClassification {
    @SerialName("ROOT_CAUSE")
    ROOT_CAUSE,

    @SerialName("CASCADING_MISS")
    CASCADING_MISS,

    @SerialName("UNATTRIBUTED")
    UNATTRIBUTED
}

@Serializable
data class TaskMissAttribution(
    val taskPath: String,
    val modulePath: String,
    val outcome: TaskOutcome,
    val durationMs: Long,
    val isIncremental: Boolean,
    val classification: CacheMissClassification,
    val directExecutedUpstreams: List<String> = emptyList(),
    val attributedRootCauses: List<String> = emptyList(),
    val executionReasons: List<String> = emptyList()
)

@Serializable
data class RootCauseSummary(
    val taskPath: String,
    val modulePath: String,
    val outcome: TaskOutcome,
    val selfDurationMs: Long,
    val isIncremental: Boolean,
    val primaryReasonKind: ReasonKind,
    val primaryReasonKey: String,
    val executionReasons: List<String> = emptyList(),
    val downstreamTaskCount: Int,
    val exclusiveDownstreamTaskCount: Int,
    val sharedDownstreamTaskCount: Int,
    val downstreamWorkMs: Long,
    val cascadingWorkMs: Long,
    val cascadingWallSpanMs: Long,
    val sampleDownstreamTasks: List<String> = emptyList()
)

@Serializable
data class ReasonGroupSummary(
    val kind: ReasonKind,
    val propertyKey: String,
    val taskCount: Int,
    val totalWorkMs: Long,
    val sampleTasks: List<String> = emptyList(),
    val sampleDetail: String
)

@Serializable
data class NonIncrementalCompile(
    val taskPath: String,
    val modulePath: String,
    val taskType: String? = null,
    val durationMs: Long,
    val classification: CacheMissClassification,
    val executionReasons: List<String> = emptyList()
)

@Serializable
data class CacheDoctorReport(
    val traceId: String,
    val joinStatus: TraceJoinStatus,
    val configurationCache: ConfigurationCacheOutcome,
    val succeeded: Boolean,
    val wallClockMs: Long,
    val totalExecutedWorkMs: Long,
    val totalTaskCount: Int,
    val executedCount: Int,
    val fromCacheCount: Int,
    val upToDateCount: Int,
    val noSourceCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val sharedDownstreamTasks: Int,
    val unmatchedTraceTasks: List<String> = emptyList(),
    val unmatchedExecutedTasks: List<String> = emptyList(),
    val rootCauses: List<RootCauseSummary> = emptyList(),
    val cascadingMisses: List<TaskMissAttribution> = emptyList(),
    val unattributedExecuted: List<TaskMissAttribution> = emptyList(),
    val reasonGroups: List<ReasonGroupSummary> = emptyList(),
    val nonIncrementalCompiles: List<NonIncrementalCompile> = emptyList()
)
