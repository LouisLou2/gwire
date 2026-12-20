package dev.gwire.core.analysis.graph

import dev.gwire.core.analysis.rules.ConfigurationFilter
import dev.gwire.core.analysis.rules.DependencyScopeClassifier
import dev.gwire.core.analysis.rules.PartitionedConfigs
import dev.gwire.core.model.DependencyScope
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.ModuleDependencyEdge
import dev.gwire.core.model.TaskGraphSnapshot

internal object GraphIndexBuilder {
    private val causalEdgeTypes = setOf(
        EdgeType.ARTIFACT_BRIDGE,
        EdgeType.TRANSFORM_BRIDGE,
        EdgeType.EXPLICIT_DEPENDS,
        EdgeType.FINALIZER
    )

    fun build(snapshot: TaskGraphSnapshot): GraphIndex {
        val activeVariant = ConfigurationFilter.inferActiveVariantPrefix(snapshot.requestedTasks)
        val isTestRoot = DependencyScopeClassifier.isTestRootRequest(snapshot.requestedTasks)

        val nodeByPath = HashMap<String, GraphNode>(snapshot.nodes.size * 2)
        val mutableTasksByModule = HashMap<String, ArrayList<String>>()
        for (node in snapshot.nodes) {
            nodeByPath[node.path] = node
            mutableTasksByModule.getOrPut(node.module) { ArrayList() }.add(node.path)
        }
        val tasksByModule = mutableTasksByModule.mapValues { (_, tasks) ->
            tasks.apply { sort() }
        }

        val outgoingCausal = HashMap<String, ArrayList<GraphEdge>>()
        val incomingCausal = HashMap<String, ArrayList<GraphEdge>>()
        val reverseDep = HashMap<String, ArrayList<GraphEdge>>()
        val incomingAll = HashMap<String, ArrayList<GraphEdge>>()
        val outgoingAll = HashMap<String, ArrayList<GraphEdge>>()

        for (edge in snapshot.edges) {
            incomingAll.getOrPut(edge.to) { ArrayList() }.add(edge)
            outgoingAll.getOrPut(edge.from) { ArrayList() }.add(edge)
            if (edge.type in causalEdgeTypes) {
                outgoingCausal.getOrPut(edge.from) { ArrayList() }.add(edge)
                incomingCausal.getOrPut(edge.to) { ArrayList() }.add(edge)
            }
            if (edge.type != EdgeType.ORDERING_ONLY && edge.type != EdgeType.FINALIZER) {
                reverseDep.getOrPut(edge.to) { ArrayList() }.add(edge)
            }
        }

        for (edges in outgoingCausal.values) edges.sortWith(GraphIndex.edgeComparator)
        for (edges in incomingAll.values) edges.sortWith(GraphIndex.edgeComparator)
        for (edges in outgoingAll.values) edges.sortWith(GraphIndex.edgeComparator)

        val modOut = HashMap<String, ArrayList<ModuleDependencyEdge>>()
        val modIn = HashMap<String, ArrayList<ModuleDependencyEdge>>()
        val directPairs = HashSet<Pair<String, String>>()
        val mainDirectPairs = HashSet<Pair<String, String>>()
        val directAdjMutable = HashMap<String, HashSet<String>>()
        val mainDirectAdjMutable = HashMap<String, HashSet<String>>()
        val configsByPairMutable = HashMap<Pair<String, String>, LinkedHashSet<String>>()
        val mainConfigsByPairMutable = HashMap<Pair<String, String>, LinkedHashSet<String>>()
        val nonMainScopeCounts = HashMap<DependencyScope, Int>()

        for (rawMe in snapshot.moduleEdges) {
            val scope = DependencyScopeClassifier.effectiveScope(rawMe)
            val me = if (rawMe.scope == scope) rawMe else rawMe.copy(scope = scope)
            modOut.getOrPut(me.fromModule) { ArrayList() }.add(me)
            modIn.getOrPut(me.toModule) { ArrayList() }.add(me)
            if (scope != DependencyScope.MAIN) {
                nonMainScopeCounts[scope] = (nonMainScopeCounts[scope] ?: 0) + 1
            }
            if (me.fromModule == me.toModule) continue
            val pair = me.fromModule to me.toModule
            directPairs.add(pair)
            directAdjMutable.getOrPut(me.fromModule) { HashSet() }.add(me.toModule)
            configsByPairMutable.getOrPut(pair) { LinkedHashSet() }.add(me.configName)
            if (scope == DependencyScope.MAIN) {
                mainDirectPairs.add(pair)
                mainDirectAdjMutable.getOrPut(me.fromModule) { HashSet() }.add(me.toModule)
                mainConfigsByPairMutable.getOrPut(pair) { LinkedHashSet() }.add(me.configName)
            }
        }
        for (list in modOut.values) list.sortWith(GraphIndex.moduleEdgeComparator)
        for (list in modIn.values) list.sortWith(GraphIndex.moduleEdgeComparator)

        val (configsByPair, partitionedByPair) = partitionPairConfigs(configsByPairMutable, activeVariant)
        val (mainConfigsByPair, mainPartitionedByPair) = partitionPairConfigs(mainConfigsByPairMutable, activeVariant)

        return GraphIndex(
            snapshot = snapshot,
            activeVariant = activeVariant,
            isTestRootRequest = isTestRoot,
            nodeByPath = nodeByPath,
            tasksByModule = tasksByModule,
            requestedTaskSet = snapshot.requestedTasks.toHashSet(),
            outgoingCausalEdges = outgoingCausal,
            incomingCausalEdges = incomingCausal,
            reverseDependencyEdges = reverseDep,
            incomingAllEdges = incomingAll,
            outgoingAllEdges = outgoingAll,
            moduleEdgesOut = modOut,
            moduleEdgesIn = modIn,
            directModulePairs = directPairs,
            mainDirectModulePairs = mainDirectPairs,
            directModuleAdj = directAdjMutable.mapValues { (_, targets) -> targets.sorted() },
            mainDirectModuleAdj = mainDirectAdjMutable.mapValues { (_, targets) -> targets.sorted() },
            moduleConfigsByPair = configsByPair,
            mainModuleConfigsByPair = mainConfigsByPair,
            partitionedConfigsByPair = partitionedByPair,
            mainPartitionedConfigsByPair = mainPartitionedByPair,
            nonMainScopeEdgeCounts = nonMainScopeCounts.toSortedMap()
        )
    }

    private fun partitionPairConfigs(
        rawConfigs: Map<Pair<String, String>, Set<String>>,
        activeVariant: String?
    ): Pair<Map<Pair<String, String>, List<String>>, Map<Pair<String, String>, PartitionedConfigs>> {
        val sortedByPair = HashMap<Pair<String, String>, List<String>>(rawConfigs.size * 2)
        val partitionedByPair = HashMap<Pair<String, String>, PartitionedConfigs>(rawConfigs.size * 2)
        for ((pair, cfgs) in rawConfigs) {
            sortedByPair[pair] = cfgs.sorted()
            partitionedByPair[pair] = ConfigurationFilter.partition(cfgs, activeVariant)
        }
        return sortedByPair to partitionedByPair
    }
}
