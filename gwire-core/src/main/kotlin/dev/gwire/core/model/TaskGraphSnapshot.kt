package dev.gwire.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val CURRENT_SCHEMA_VERSION = 1
const val CURRENT_EXTRACTOR_VERSION = "2.0.0"

@Serializable
enum class EdgeType {
    ARTIFACT_BRIDGE,
    TRANSFORM_BRIDGE,
    EXPLICIT_DEPENDS,
    ORDERING_ONLY,
    FINALIZER
}

@Serializable
enum class EdgeProvenance {
    OBSERVED,
    DECLARED,
    INFERRED
}

@Serializable
enum class DependencyScope {
    @SerialName("MAIN")
    MAIN,

    @SerialName("TEST")
    TEST,

    @SerialName("ANDROID_TEST")
    ANDROID_TEST,

    @SerialName("LINT")
    LINT,

    @SerialName("UNKNOWN")
    UNKNOWN
}

@Serializable
enum class TaskRole {
    @SerialName("WORK")
    WORK,

    @SerialName("LIFECYCLE_ANCHOR")
    LIFECYCLE_ANCHOR,

    @SerialName("UNKNOWN")
    UNKNOWN
}

@Serializable
data class CollectorMetadata(
    val gradleVersion: String,
    val extractorVersion: String,
    val flags: List<String>,
    val hooksFired: Boolean = true,
    val gitBranch: String? = null,
    val gitShortSha: String? = null
)

@Serializable
data class ModuleDependencyEdge(
    val fromModule: String,
    val toModule: String,
    val configName: String,
    val scope: DependencyScope = DependencyScope.UNKNOWN
)

@Serializable
data class GraphNode(
    val path: String,
    val module: String,
    val taskType: String,
    val inDegree: Int,
    val outDegree: Int,
    val taskRole: TaskRole = TaskRole.UNKNOWN
)

@Serializable
data class GraphEdge(
    val from: String,
    val to: String,
    val type: EdgeType,
    val provenance: EdgeProvenance,
    val configName: String? = null,
    val isCrossModule: Boolean
)

@Serializable
data class ModuleConfigAvoidance(
    val module: String,
    val registeredTasks: Int,
    val realizedBeforeGraph: Int,
    val realizedAtWhenReady: Int,
    val neededInGraph: Int,
    val extraDuringGraphCalc: Int
)

@Serializable
data class ConfigurationAvoidanceSummary(
    val totalModules: Int,
    val registeredTasks: Int,
    val realizedBeforeGraph: Int,
    val realizedAtWhenReady: Int,
    val neededInGraph: Int,
    val extraDuringGraphCalc: Int,
    val modules: List<ModuleConfigAvoidance> = emptyList()
)

@Serializable
data class TaskGraphSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val generatedAt: String? = null,
    val collector: CollectorMetadata? = null,
    val rootProject: String,
    val requestedTasks: List<String>,
    val modulePlugins: Map<String, List<String>> = emptyMap(),
    val moduleEdges: List<ModuleDependencyEdge> = emptyList(),
    val nodes: List<GraphNode>,
    val edges: List<GraphEdge>,
    val configurationAvoidance: ConfigurationAvoidanceSummary? = null
)
