package dev.gwire.core.analysis.diff

import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.ModuleDependencyEdge
import dev.gwire.core.model.TaskGraphSnapshot
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class DiffWarningKind {
    @SerialName("MISSING_COLLECTOR")
    MISSING_COLLECTOR,

    @SerialName("GRADLE_VERSION_MISMATCH")
    GRADLE_VERSION_MISMATCH,

    @SerialName("EXTRACTOR_VERSION_MISMATCH")
    EXTRACTOR_VERSION_MISMATCH,

    @SerialName("REQUESTED_TASKS_MISMATCH")
    REQUESTED_TASKS_MISMATCH
}

@Serializable
data class DiffWarning(
    val kind: DiffWarningKind,
    val message: String
)

@Serializable
data class GraphDiff(
    val baselineRootProject: String,
    val currentRootProject: String,
    val structuredWarnings: List<DiffWarning> = emptyList(),
    val addedNodes: List<GraphNode>,
    val removedNodes: List<GraphNode>,
    val addedEdges: List<GraphEdge>,
    val removedEdges: List<GraphEdge>,
    val addedModuleEdges: List<ModuleDependencyEdge>,
    val removedModuleEdges: List<ModuleDependencyEdge>
) {
    val isEmpty: Boolean
        get() = addedNodes.isEmpty() &&
            removedNodes.isEmpty() &&
            addedEdges.isEmpty() &&
            removedEdges.isEmpty() &&
            addedModuleEdges.isEmpty() &&
            removedModuleEdges.isEmpty()
}

/**
 * Pure structural differ between two [TaskGraphSnapshot] instances with cross-version and
 * requested-root guardrail warnings.
 */
object GraphDiffer {
    fun diff(baseline: TaskGraphSnapshot, current: TaskGraphSnapshot): GraphDiff {
        val structuredWarnings = collectMetadataWarnings(baseline, current)

        val baselineNodesByPath = HashMap<String, GraphNode>(baseline.nodes.size * 2)
        for (node in baseline.nodes) baselineNodesByPath[node.path] = node
        val currentNodesByPath = HashMap<String, GraphNode>(current.nodes.size * 2)
        for (node in current.nodes) currentNodesByPath[node.path] = node

        val addedNodes = current.nodes.filter { it.path !in baselineNodesByPath }.sortedBy { it.path }
        val removedNodes = baseline.nodes.filter { it.path !in currentNodesByPath }.sortedBy { it.path }

        val baselineEdgeSet = baseline.edges.toHashSet()
        val currentEdgeSet = current.edges.toHashSet()
        val addedEdges = current.edges.filter { it !in baselineEdgeSet }.sortedWith(GraphIndex.edgeComparator)
        val removedEdges = baseline.edges.filter { it !in currentEdgeSet }.sortedWith(GraphIndex.edgeComparator)

        val baselineModuleEdgeSet = baseline.moduleEdges.toHashSet()
        val currentModuleEdgeSet = current.moduleEdges.toHashSet()
        val addedModuleEdges = current.moduleEdges.filter { it !in baselineModuleEdgeSet }
            .sortedWith(GraphIndex.moduleEdgeComparator)
        val removedModuleEdges = baseline.moduleEdges.filter { it !in currentModuleEdgeSet }
            .sortedWith(GraphIndex.moduleEdgeComparator)

        return GraphDiff(
            baselineRootProject = baseline.rootProject,
            currentRootProject = current.rootProject,
            structuredWarnings = structuredWarnings,
            addedNodes = addedNodes,
            removedNodes = removedNodes,
            addedEdges = addedEdges,
            removedEdges = removedEdges,
            addedModuleEdges = addedModuleEdges,
            removedModuleEdges = removedModuleEdges
        )
    }

    private fun collectMetadataWarnings(
        baseline: TaskGraphSnapshot,
        current: TaskGraphSnapshot
    ): List<DiffWarning> {
        val warnings = ArrayList<DiffWarning>()
        val baseCollector = baseline.collector
        val currCollector = current.collector

        if (baseCollector == null) {
            warnings.add(
                DiffWarning(
                    DiffWarningKind.MISSING_COLLECTOR,
                    "Baseline snapshot has unknown collector provenance (collector is null)."
                )
            )
        }
        if (currCollector == null) {
            warnings.add(
                DiffWarning(
                    DiffWarningKind.MISSING_COLLECTOR,
                    "Current snapshot has unknown collector provenance (collector is null)."
                )
            )
        }
        if (baseCollector != null && currCollector != null) {
            if (baseCollector.gradleVersion != currCollector.gradleVersion) {
                warnings.add(
                    DiffWarning(
                        DiffWarningKind.GRADLE_VERSION_MISMATCH,
                        "Gradle version mismatch between snapshots: baseline=${baseCollector.gradleVersion}, current=${currCollector.gradleVersion}."
                    )
                )
            }
            if (baseCollector.extractorVersion != currCollector.extractorVersion) {
                warnings.add(
                    DiffWarning(
                        DiffWarningKind.EXTRACTOR_VERSION_MISMATCH,
                        "Extractor version mismatch between snapshots: baseline=${baseCollector.extractorVersion}, current=${currCollector.extractorVersion}."
                    )
                )
            }
        }
        if (baseline.requestedTasks.sorted() != current.requestedTasks.sorted()) {
            warnings.add(
                DiffWarning(
                    DiffWarningKind.REQUESTED_TASKS_MISMATCH,
                    "Requested tasks differ between snapshots: baseline=${baseline.requestedTasks}, current=${current.requestedTasks}."
                )
            )
        }
        return warnings
    }
}
