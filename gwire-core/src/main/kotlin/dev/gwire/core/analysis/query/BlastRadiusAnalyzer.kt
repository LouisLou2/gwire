package dev.gwire.core.analysis.query

import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.rules.PartitionedConfigs
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.TaskGraphSnapshot

/**
 * Pure in-memory downstream BFS analyzer computing module-level and task-level impact
 * (OBSERVED vs. INFERRED) when a target task or module changes.
 */
object BlastRadiusAnalyzer {
    private class ModuleCountAcc {
        var observed = 0
        var inferred = 0
    }

    fun analyze(snapshot: TaskGraphSnapshot, target: String): BlastRadiusResult =
        analyze(GraphIndex.from(snapshot), target, granularity = null)

    fun analyze(
        index: GraphIndex,
        target: String,
        granularity: BlastGranularity? = null
    ): BlastRadiusResult {
        val targetKind: BlastTargetKind
        val seedTasks: List<String>
        val seedModules: List<String>
        when (target) {
            in index.nodeByPath -> {
                targetKind = BlastTargetKind.TASK
                seedTasks = listOf(target)
                seedModules = listOf(index.moduleOf(target))
            }
            in index.tasksByModule -> {
                targetKind = BlastTargetKind.MODULE
                seedTasks = index.tasksByModule[target]!!
                seedModules = listOf(target)
            }
            else -> {
                return BlastRadiusResult(
                    target = target,
                    targetKind = BlastTargetKind.UNKNOWN,
                    granularity = granularity ?: BlastGranularity.TASK,
                    targetExists = false,
                    seedTasks = emptyList(),
                    impactedModules = emptyList(),
                    observedImpactedTasks = emptyList(),
                    inferredImpactedTasks = emptyList(),
                    affectedRootTasks = emptyList(),
                    impactEdges = emptyList(),
                    suggestions = index.suggestEndpoints(target)
                )
            }
        }

        val resolvedGranularity = granularity ?: if (targetKind == BlastTargetKind.MODULE) {
            BlastGranularity.MODULE
        } else {
            BlastGranularity.TASK
        }

        val observedReached = bfsDownstream(seedTasks, index.reverseDependencyEdges, includeInferred = false).first
        val (allReached, impactEdgeSet) = bfsDownstream(seedTasks, index.reverseDependencyEdges, includeInferred = true)

        val seedSet = seedTasks.toHashSet()
        val observedImpactedTasks = ArrayList<String>()
        val inferredImpactedTasks = ArrayList<String>()
        val impactedModuleSet = HashSet<String>()
        val moduleCounts = HashMap<String, ModuleCountAcc>()

        for (taskPath in allReached) {
            if (taskPath in seedSet) continue
            val module = index.moduleOf(taskPath)
            impactedModuleSet.add(module)
            val acc = moduleCounts.getOrPut(module) { ModuleCountAcc() }
            if (taskPath in observedReached) {
                observedImpactedTasks.add(taskPath)
                acc.observed++
            } else {
                inferredImpactedTasks.add(taskPath)
                acc.inferred++
            }
        }
        observedImpactedTasks.sort()
        inferredImpactedTasks.sort()

        val affectedRootSet = LinkedHashSet<String>()
        for (req in index.snapshot.requestedTasks) {
            if (req in seedSet || req in allReached) affectedRootSet.add(req)
        }

        val sortedImpactEdges = ArrayList<GraphEdge>(impactEdgeSet)
        sortedImpactEdges.sortWith(GraphIndex.edgeComparator)
        val moduleGraph = buildModuleGraph(seedModules, impactedModuleSet, moduleCounts, sortedImpactEdges, index)

        return BlastRadiusResult(
            target = target,
            targetKind = targetKind,
            granularity = resolvedGranularity,
            targetExists = true,
            seedModules = seedModules,
            seedTasks = seedTasks,
            impactedModules = impactedModuleSet.sorted(),
            observedImpactedTasks = observedImpactedTasks,
            inferredImpactedTasks = inferredImpactedTasks,
            affectedRootTasks = affectedRootSet.sorted(),
            impactEdges = sortedImpactEdges,
            moduleGraph = moduleGraph
        )
    }

    private fun buildModuleGraph(
        seedModules: List<String>,
        impactedModules: Set<String>,
        moduleCounts: Map<String, ModuleCountAcc>,
        impactEdges: List<GraphEdge>,
        index: GraphIndex
    ): ModuleBlastGraph {
        val seedModuleSet = seedModules.toHashSet()
        val allGraphModules = LinkedHashSet<String>().apply {
            addAll(seedModules)
            addAll(impactedModules)
        }

        val nodes = allGraphModules.map { mod ->
            val counts = moduleCounts[mod]
            val obs = counts?.observed ?: 0
            val inf = counts?.inferred ?: 0
            ModuleBlastNode(
                module = mod,
                isSeed = mod in seedModuleSet,
                impactedTaskCount = obs + inf,
                observedTaskCount = obs,
                inferredTaskCount = inf,
                totalModuleTasks = index.tasksByModule[mod]?.size ?: 0
            )
        }.sortedWith(
            compareByDescending<ModuleBlastNode> { it.isSeed }
                .thenByDescending { it.impactedTaskCount }
                .thenBy { it.module }
        )

        val edgeAccByPair = HashMap<Pair<String, String>, ModuleCountAcc>()
        for ((from, to, _, provenance) in impactEdges) {
            val fromMod = index.moduleOf(from)
            val toMod = index.moduleOf(to)
            if (fromMod == toMod) continue
            val acc = edgeAccByPair.getOrPut(fromMod to toMod) { ModuleCountAcc() }
            if (provenance == EdgeProvenance.INFERRED) acc.inferred++ else acc.observed++
        }

        val edges = edgeAccByPair.entries.map { (pair, acc) ->
            val partitioned = index.partitionedConfigsByPair[pair] ?: PartitionedConfigs(emptyList(), emptyList())
            ModuleBlastEdge(
                fromModule = pair.first,
                toModule = pair.second,
                taskEdgeCount = acc.observed + acc.inferred,
                observedEdgeCount = acc.observed,
                inferredEdgeCount = acc.inferred,
                primaryConfigs = partitioned.primaryConfigs,
                secondaryConfigs = partitioned.secondaryConfigs
            )
        }.sortedWith(
            compareByDescending<ModuleBlastEdge> { it.taskEdgeCount }
                .thenBy { it.fromModule }
                .thenBy { it.toModule }
        )

        return ModuleBlastGraph(nodes = nodes, edges = edges)
    }

    private fun bfsDownstream(
        seedTasks: List<String>,
        reverseDepEdges: Map<String, List<GraphEdge>>,
        includeInferred: Boolean
    ): Pair<Set<String>, Set<GraphEdge>> {
        val reached = HashSet<String>(seedTasks.size * 2)
        val queue = ArrayDeque<String>()
        val collectedEdges = HashSet<GraphEdge>()

        for (seed in seedTasks) {
            if (reached.add(seed)) queue.addLast(seed)
        }
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            for (edge in reverseDepEdges[current] ?: continue) {
                if (!includeInferred && edge.provenance == EdgeProvenance.INFERRED) continue
                if (includeInferred) collectedEdges.add(edge)
                if (reached.add(edge.from)) queue.addLast(edge.from)
            }
        }
        return reached to collectedEdges
    }
}
