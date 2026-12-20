package dev.gwire.server

import dev.gwire.core.cache.CachedSnapshotMeta
import dev.gwire.core.model.TaskGraphSnapshot
import dev.gwire.core.trace.model.ConfigurationCacheOutcome
import dev.gwire.core.trace.model.TraceListEntry
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class RunCapability {
    @SerialName("static_graph")
    STATIC_GRAPH,

    @SerialName("config_avoidance")
    CONFIG_AVOIDANCE,

    @SerialName("execution_trace")
    EXECUTION_TRACE,

    @SerialName("cache_diagnostics")
    CACHE_DIAGNOSTICS
}

@Serializable
enum class UnavailableReasonCode {
    @SerialName("NO_TRACE_RECORDED")
    NO_TRACE_RECORDED,

    @SerialName("LEGACY_EXTRACTOR")
    LEGACY_EXTRACTOR
}

@Serializable
data class CapabilityStatus(
    val available: Boolean,
    val reasonCode: UnavailableReasonCode? = null,
    val detail: String? = null
)

@Serializable
data class UiTraceRef(
    val traceId: String,
    val recordedAt: String,
    val requestedTasks: List<String>,
    val wallClockMs: Long,
    val succeeded: Boolean,
    val configurationCache: ConfigurationCacheOutcome
)

@Serializable
data class UiSnapshotMeta(
    val id: String,
    val fileName: String,
    val rootProject: String,
    val requestedTasks: List<String>,
    val generatedAt: String? = null,
    val gradleVersion: String? = null,
    val extractorVersion: String? = null,
    val hooksFired: Boolean? = null,
    val gitBranch: String? = null,
    val gitShortSha: String? = null,
    val nodeCount: Int,
    val edgeCount: Int,
    val isActive: Boolean = false,
    val traces: List<UiTraceRef> = emptyList(),
    val capabilities: Map<RunCapability, CapabilityStatus> = emptyMap()
)

/**
 * Single-point backend evaluator for [RunCapability] availability so the frontend never guesses
 * capability support from raw version strings.
 */
internal object RunCapabilitiesEvaluator {
    fun evaluate(snapshot: TaskGraphSnapshot, hasExecutionTraces: Boolean = false): Map<RunCapability, CapabilityStatus> =
        evaluate(
            hasConfigurationAvoidance = snapshot.configurationAvoidance != null,
            hasExecutionTraces = hasExecutionTraces
        )

    fun evaluate(
        hasConfigurationAvoidance: Boolean,
        hasExecutionTraces: Boolean = false
    ): Map<RunCapability, CapabilityStatus> {
        val configAvoidanceStatus = if (hasConfigurationAvoidance) {
            CapabilityStatus(available = true)
        } else {
            CapabilityStatus(
                available = false,
                reasonCode = UnavailableReasonCode.LEGACY_EXTRACTOR,
                detail = "Re-run extraction with gwire >= 2.0.0 to capture configuration-avoidance telemetry."
            )
        }
        val traceStatus = if (hasExecutionTraces) {
            CapabilityStatus(available = true)
        } else {
            CapabilityStatus(
                available = false,
                reasonCode = UnavailableReasonCode.NO_TRACE_RECORDED,
                detail = "Run 'gwire run <task>' (e.g. :app:assembleDebug or assemble) to record execution telemetry."
            )
        }
        return linkedMapOf(
            RunCapability.STATIC_GRAPH to CapabilityStatus(available = true),
            RunCapability.CONFIG_AVOIDANCE to configAvoidanceStatus,
            RunCapability.EXECUTION_TRACE to traceStatus,
            RunCapability.CACHE_DIAGNOSTICS to traceStatus
        )
    }

    fun toUiTraceRef(entry: TraceListEntry): UiTraceRef = UiTraceRef(
        traceId = entry.traceId,
        recordedAt = entry.recordedAt,
        requestedTasks = entry.requestedTasks,
        wallClockMs = entry.wallClockMs,
        succeeded = entry.succeeded,
        configurationCache = entry.configurationCache
    )

    fun toUiMeta(meta: CachedSnapshotMeta, traces: List<UiTraceRef> = emptyList()): UiSnapshotMeta = UiSnapshotMeta(
        id = meta.id,
        fileName = meta.fileName,
        rootProject = meta.rootProject,
        requestedTasks = meta.requestedTasks,
        generatedAt = meta.generatedAt,
        gradleVersion = meta.gradleVersion,
        extractorVersion = meta.extractorVersion,
        hooksFired = meta.hooksFired,
        gitBranch = meta.gitBranch,
        gitShortSha = meta.gitShortSha,
        nodeCount = meta.nodeCount,
        edgeCount = meta.edgeCount,
        isActive = meta.isActive,
        traces = traces,
        capabilities = evaluate(
            hasConfigurationAvoidance = meta.hasConfigurationAvoidance,
            hasExecutionTraces = traces.isNotEmpty()
        )
    )
}
