package dev.gwire.core.analysis.graph

import dev.gwire.core.analysis.query.PathStep
import dev.gwire.core.analysis.rules.PluginAttribution
import dev.gwire.core.analysis.rules.PluginAttributor
import dev.gwire.core.analysis.rules.TieredPlugins
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.ModuleDependencyEdge
import dev.gwire.core.model.TaskGraphSnapshot
import kotlinx.serialization.Serializable

@Serializable
data class NodeExplanation(
    val targetTask: String,
    val node: GraphNode?,
    val isRequestedRoot: Boolean,
    val pluginAttribution: PluginAttribution? = null,
    val modulePlugins: List<String>,
    val tieredPlugins: TieredPlugins = TieredPlugins(emptyList(), emptyList()),
    val incomingEdges: List<PathStep>,
    val outgoingEdges: List<PathStep>,
    val moduleEdgesOut: List<ModuleDependencyEdge>,
    val moduleEdgesIn: List<ModuleDependencyEdge>,
    val moduleEntryRoots: List<String> = emptyList(),
    val moduleExportedSurface: List<String> = emptyList(),
    val suggestions: List<String> = emptyList()
)

/**
 * Pure in-memory inspector explaining a single task node's incoming/outgoing wiring and module context.
 */
object NodeExplainer {
    fun explain(snapshot: TaskGraphSnapshot, targetTask: String): NodeExplanation =
        explain(GraphIndex.from(snapshot), targetTask)

    fun explain(index: GraphIndex, targetTask: String): NodeExplanation {
        val targetNode = index.nodeByPath[targetTask] ?: return NodeExplanation(
            targetTask = targetTask,
            node = null,
            isRequestedRoot = false,
            modulePlugins = emptyList(),
            incomingEdges = emptyList(),
            outgoingEdges = emptyList(),
            moduleEdgesOut = emptyList(),
            moduleEdgesIn = emptyList(),
            suggestions = index.suggestTasks(targetTask)
        )

        val incomingSteps = index.incomingAllEdges[targetTask].orEmpty().map { index.attributeEdge(it) }
        val outgoingSteps = index.outgoingAllEdges[targetTask].orEmpty().map { index.attributeEdge(it) }

        val module = targetNode.module
        val modulePlugins = index.snapshot.modulePlugins[module].orEmpty()
        val crossInByTask = HashMap<String, Int>()
        val entryRoots = LinkedHashSet<String>()
        for (modTask in index.tasksByModule[module].orEmpty()) {
            if (modTask in index.requestedTaskSet) {
                entryRoots.add(modTask)
            }
            index.reverseDependencyEdges[modTask].orEmpty().forEach { inEdge ->
                if (inEdge.type == EdgeType.ORDERING_ONLY || inEdge.type == EdgeType.FINALIZER) return@forEach
                if (inEdge.isCrossModule) {
                    entryRoots.add(modTask)
                    crossInByTask[modTask] = (crossInByTask[modTask] ?: 0) + 1
                }
            }
        }
        val exportedSurface = crossInByTask.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }

        return NodeExplanation(
            targetTask = targetTask,
            node = targetNode,
            isRequestedRoot = targetTask in index.requestedTaskSet,
            pluginAttribution = PluginAttributor.attribute(targetNode.taskType, modulePlugins),
            modulePlugins = modulePlugins,
            tieredPlugins = PluginAttributor.classifyModulePlugins(modulePlugins),
            incomingEdges = incomingSteps,
            outgoingEdges = outgoingSteps,
            moduleEdgesOut = index.moduleEdgesOut[module].orEmpty(),
            moduleEdgesIn = index.moduleEdgesIn[module].orEmpty(),
            moduleEntryRoots = entryRoots.sorted(),
            moduleExportedSurface = exportedSurface
        )
    }
}
