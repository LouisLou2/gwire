package dev.gwire.core.analysis.graph

import dev.gwire.core.analysis.query.PathStep
import dev.gwire.core.analysis.rules.ConfigurationFilter
import dev.gwire.core.analysis.rules.PartitionedConfigs
import dev.gwire.core.model.DependencyScope
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.ModuleDependencyEdge
import dev.gwire.core.model.TaskGraphSnapshot

/**
 * Immutable pre-indexed view over a [TaskGraphSnapshot] shared across core analyzers, CLI commands,
 * and `GwireUiServer` so node lookups, adjacencies, scope classification, and partitioned configs are built once.
 */
class GraphIndex internal constructor(
    val snapshot: TaskGraphSnapshot,
    val activeVariant: String?,
    val isTestRootRequest: Boolean,
    val nodeByPath: Map<String, GraphNode>,
    val tasksByModule: Map<String, List<String>>,
    val requestedTaskSet: Set<String>,
    val outgoingCausalEdges: Map<String, List<GraphEdge>>,
    val incomingCausalEdges: Map<String, List<GraphEdge>>,
    val reverseDependencyEdges: Map<String, List<GraphEdge>>,
    val incomingAllEdges: Map<String, List<GraphEdge>>,
    val outgoingAllEdges: Map<String, List<GraphEdge>>,
    val moduleEdgesOut: Map<String, List<ModuleDependencyEdge>>,
    val moduleEdgesIn: Map<String, List<ModuleDependencyEdge>>,
    val directModulePairs: Set<Pair<String, String>>,
    val mainDirectModulePairs: Set<Pair<String, String>>,
    val directModuleAdj: Map<String, List<String>>,
    val mainDirectModuleAdj: Map<String, List<String>>,
    val moduleConfigsByPair: Map<Pair<String, String>, List<String>>,
    val mainModuleConfigsByPair: Map<Pair<String, String>, List<String>>,
    val partitionedConfigsByPair: Map<Pair<String, String>, PartitionedConfigs>,
    val mainPartitionedConfigsByPair: Map<Pair<String, String>, PartitionedConfigs>,
    val nonMainScopeEdgeCounts: Map<DependencyScope, Int>
) {
    val activeModules: Set<String>
        get() = tasksByModule.keys

    fun moduleOf(taskPath: String): String =
        nodeByPath[taskPath]?.module ?: extractModulePath(taskPath)

    fun partitionConfigs(configs: Collection<String>): PartitionedConfigs =
        ConfigurationFilter.partition(configs, activeVariant)

    fun attributeEdge(edge: GraphEdge): PathStep {
        if (!edge.isCrossModule) {
            return PathStep(edge = edge)
        }
        val fromMod = moduleOf(edge.from)
        val toMod = moduleOf(edge.to)
        val pair = fromMod to toMod
        val useMainOnly = !isTestRootRequest
        val directPairs = if (useMainOnly) mainDirectModulePairs else directModulePairs
        val relationNote = if (pair in directPairs) {
            "Direct task & module coupling ($fromMod -> $toMod)"
        } else if (snapshot.moduleEdges.isNotEmpty()) {
            "Direct task edge bridging module pair $fromMod -> $toMod (indirect in MAIN module dependencies)"
        } else {
            null
        }

        val explicitCfg = edge.configName
        if (explicitCfg != null) {
            val partitioned = partitionConfigs(listOf(explicitCfg))
            return PathStep(
                edge = edge,
                primaryConfigs = partitioned.primaryConfigs,
                secondaryConfigs = partitioned.secondaryConfigs,
                couplingRelationNote = relationNote
            )
        }
        val primaryConfigsMap = if (useMainOnly) mainModuleConfigsByPair else moduleConfigsByPair
        val allConfigs = primaryConfigsMap[pair] ?: moduleConfigsByPair[pair].orEmpty()
        val partitioned = (if (useMainOnly) mainPartitionedConfigsByPair[pair] else null)
            ?: partitionedConfigsByPair[pair]
            ?: PartitionedConfigs(emptyList(), emptyList())
        return PathStep(
            edge = edge,
            moduleConfigs = allConfigs,
            primaryConfigs = partitioned.primaryConfigs,
            secondaryConfigs = partitioned.secondaryConfigs,
            couplingRelationNote = relationNote
        )
    }

    fun suggestTasks(query: String, limit: Int = 5): List<String> {
        val lowerQuery = query.lowercase()
        val taskName = query.substringAfterLast(':').lowercase()
        val matches = ArrayList<String>()
        for ((path, _, _, _, _) in snapshot.nodes) {
            val lowerPath = path.lowercase()
            if (lowerPath.contains(lowerQuery) || (taskName.isNotEmpty() && lowerPath.endsWith(taskName))) {
                matches.add(path)
            }
        }
        matches.sort()
        return if (matches.size <= limit) matches else matches.subList(0, limit)
    }

    fun suggestEndpoints(query: String, limit: Int = 5): List<String> {
        val lowerQuery = query.lowercase()
        val queryModule = if (query.contains(':')) query.substringBeforeLast(':').lowercase() else ""
        val combined = LinkedHashSet<String>()

        val matchingModules = activeModules
            .filter { mod ->
                val lowerMod = mod.lowercase()
                lowerMod.contains(lowerQuery) || (queryModule.isNotEmpty() && lowerMod == queryModule)
            }
            .sorted()
        for (mod in matchingModules) {
            if (combined.size >= limit) break
            combined.add(mod)
        }
        for (taskSuggestion in suggestTasks(query, limit)) {
            if (combined.size >= limit) break
            combined.add(taskSuggestion)
        }
        if (combined.size < limit && queryModule.isNotEmpty()) {
            val sameModuleTasks = snapshot.nodes
                .filter { it.module.lowercase() == queryModule }
                .map { it.path }
                .sorted()
            for (taskPath in sameModuleTasks) {
                if (combined.size >= limit) break
                combined.add(taskPath)
            }
        }
        return combined.toList()
    }

    companion object {
        internal val edgeComparator = compareBy<GraphEdge>(
            { it.from },
            { it.to },
            { it.type.name },
            { it.provenance.name },
            { it.configName ?: "" }
        )

        internal val moduleEdgeComparator = compareBy<ModuleDependencyEdge>(
            { it.fromModule },
            { it.toModule },
            { it.configName }
        )

        fun extractModulePath(taskPath: String): String {
            val lastColon = taskPath.lastIndexOf(':')
            return if (lastColon <= 0) ":" else taskPath.substring(0, lastColon)
        }

        fun from(snapshot: TaskGraphSnapshot): GraphIndex = GraphIndexBuilder.build(snapshot)
    }
}
