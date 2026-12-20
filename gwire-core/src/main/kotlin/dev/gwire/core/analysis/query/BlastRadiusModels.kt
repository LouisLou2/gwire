package dev.gwire.core.analysis.query

import dev.gwire.core.model.GraphEdge
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class BlastTargetKind {
    TASK,
    MODULE,
    UNKNOWN
}

@Serializable
enum class BlastGranularity {
    @SerialName("task")
    TASK,

    @SerialName("module")
    MODULE
}

@Serializable
data class ModuleBlastNode(
    val module: String,
    val isSeed: Boolean,
    val impactedTaskCount: Int,
    val observedTaskCount: Int,
    val inferredTaskCount: Int,
    val totalModuleTasks: Int
)

@Serializable
data class ModuleBlastEdge(
    val fromModule: String,
    val toModule: String,
    val taskEdgeCount: Int,
    val observedEdgeCount: Int,
    val inferredEdgeCount: Int,
    val primaryConfigs: List<String> = emptyList(),
    val secondaryConfigs: List<String> = emptyList()
)

@Serializable
data class ModuleBlastGraph(
    val nodes: List<ModuleBlastNode>,
    val edges: List<ModuleBlastEdge>
)

@Serializable
data class BlastRadiusResult(
    val target: String,
    val targetKind: BlastTargetKind,
    val granularity: BlastGranularity = if (targetKind == BlastTargetKind.MODULE) BlastGranularity.MODULE else BlastGranularity.TASK,
    val targetExists: Boolean,
    val seedModules: List<String> = emptyList(),
    val seedTasks: List<String>,
    val impactedModules: List<String>,
    val observedImpactedTasks: List<String>,
    val inferredImpactedTasks: List<String>,
    val affectedRootTasks: List<String>,
    val impactEdges: List<GraphEdge>,
    val moduleGraph: ModuleBlastGraph = ModuleBlastGraph(emptyList(), emptyList()),
    val suggestions: List<String> = emptyList()
) {
    val totalImpactedTasks: Int
        get() = observedImpactedTasks.size + inferredImpactedTasks.size
}
