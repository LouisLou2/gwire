package dev.gwire.core.analysis.graph

import dev.gwire.core.analysis.rules.DependencyScopeClassifier
import dev.gwire.core.analysis.rules.PluginAttributor
import dev.gwire.core.model.DependencyScope
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.TaskGraphSnapshot

/**
 * Pure in-memory analyzer grouping tasks by module, partitioning scopes & plugins, detecting
 * module dependency cycles, and resolving intermediate paths for transitive couplings.
 */
object ModuleAnalyzer {
    private class MutableCouplingAcc {
        val configs = LinkedHashSet<String>()
        val taskBridges = ArrayList<TaskBridgeEdge>()
        var taskEdgeCount = 0
        var observedEdgeCount = 0
        var declaredEdgeCount = 0
        var inferredEdgeCount = 0
    }

    private val taskBridgeComparator = compareBy<TaskBridgeEdge>(
        { it.from },
        { it.to },
        { it.type.name },
        { it.configName ?: "" }
    )

    fun analyze(snapshot: TaskGraphSnapshot, includeAllScopes: Boolean = false): ModulesReport =
        analyze(GraphIndex.from(snapshot), includeAllScopes)

    fun analyze(index: GraphIndex, includeAllScopes: Boolean = false): ModulesReport {
        val snapshot = index.snapshot
        val activeModules = index.activeModules
        val filterMainOnly = !includeAllScopes && !index.isTestRootRequest

        val fanInModules = HashMap<String, HashSet<String>>()
        val fanOutModules = HashMap<String, HashSet<String>>()
        val taskFanIn = HashMap<String, Int>()
        val taskFanOut = HashMap<String, Int>()
        val crossFanInByTask = HashMap<String, Int>()
        val entryTasksByModule = HashMap<String, HashSet<String>>()
        val couplingByPair = HashMap<Pair<String, String>, MutableCouplingAcc>()

        for (task in index.requestedTaskSet) {
            val mod = index.moduleOf(task)
            if (mod in activeModules) entryTasksByModule.getOrPut(mod) { HashSet() }.add(task)
        }

        for ((from, to, type, provenance, configName, _) in snapshot.edges) {
            if (type == EdgeType.ORDERING_ONLY || type == EdgeType.FINALIZER) continue
            val fromMod = index.moduleOf(from)
            val toMod = index.moduleOf(to)
            if (fromMod == toMod) continue

            fanInModules.getOrPut(toMod) { HashSet() }.add(fromMod)
            fanOutModules.getOrPut(fromMod) { HashSet() }.add(toMod)
            taskFanIn[toMod] = (taskFanIn[toMod] ?: 0) + 1
            taskFanOut[fromMod] = (taskFanOut[fromMod] ?: 0) + 1
            crossFanInByTask[to] = (crossFanInByTask[to] ?: 0) + 1
            if (toMod in activeModules) {
                entryTasksByModule.getOrPut(toMod) { HashSet() }.add(to)
            }

            val acc = couplingByPair.getOrPut(fromMod to toMod) { MutableCouplingAcc() }
            acc.taskEdgeCount++
            when (provenance) {
                EdgeProvenance.OBSERVED -> acc.observedEdgeCount++
                EdgeProvenance.DECLARED -> acc.declaredEdgeCount++
                EdgeProvenance.INFERRED -> acc.inferredEdgeCount++
            }
            if (configName != null) acc.configs.add(configName)
            acc.taskBridges.add(TaskBridgeEdge(from, to, type, provenance, configName))
        }

        val hiddenPairs = HashSet<Pair<String, String>>()
        for (rawMe in snapshot.moduleEdges) {
            if (rawMe.fromModule == rawMe.toModule) continue
            if (rawMe.fromModule !in activeModules || rawMe.toModule !in activeModules) continue
            val scope = DependencyScopeClassifier.effectiveScope(rawMe)
            val pair = rawMe.fromModule to rawMe.toModule
            if (filterMainOnly && scope != DependencyScope.MAIN) {
                hiddenPairs.add(pair)
                continue
            }
            fanInModules.getOrPut(rawMe.toModule) { HashSet() }.add(rawMe.fromModule)
            fanOutModules.getOrPut(rawMe.fromModule) { HashSet() }.add(rawMe.toModule)
            couplingByPair.getOrPut(pair) { MutableCouplingAcc() }.configs.add(rawMe.configName)
        }
        val undisclosedOnlyPairsCount = hiddenPairs.count { it !in couplingByPair }

        val moduleSummaries = index.tasksByModule.entries.map { (module, tasks) ->
            val rawPlugins = snapshot.modulePlugins[module].orEmpty()
            val entryRoots = entryTasksByModule[module]?.sorted().orEmpty()
            val exportedSurface = tasks
                .filter { (crossFanInByTask[it] ?: 0) > 0 }
                .sortedWith(compareByDescending<String> { crossFanInByTask[it] ?: 0 }.thenBy { it })
            ModuleSummary(
                module = module,
                taskCount = tasks.size,
                fanInModules = fanInModules[module]?.size ?: 0,
                fanOutModules = fanOutModules[module]?.size ?: 0,
                taskFanIn = taskFanIn[module] ?: 0,
                taskFanOut = taskFanOut[module] ?: 0,
                plugins = rawPlugins,
                tieredPlugins = PluginAttributor.classifyModulePlugins(rawPlugins),
                entryRoots = entryRoots,
                exportedSurface = exportedSurface
            )
        }.sortedWith(
            compareByDescending<ModuleSummary> { it.fanInModules }
                .thenByDescending { it.taskFanIn }
                .thenBy { it.module }
        )

        val directPairs = if (filterMainOnly) index.mainDirectModulePairs else index.directModulePairs
        val directAdj = if (filterMainOnly) index.mainDirectModuleAdj else index.directModuleAdj
        val couplings = couplingByPair.entries.map { (pair, acc) ->
            val hasDirect = pair in directPairs
            val isDirect = hasDirect || (snapshot.moduleEdges.isEmpty() && acc.configs.isNotEmpty())
            val transitiveVia = if (!hasDirect && snapshot.moduleEdges.isNotEmpty()) {
                ModuleGraphAlgorithms.findShortestIntermediatePath(pair.first, pair.second, directAdj)
            } else {
                emptyList()
            }
            val partitioned = (if (filterMainOnly) index.mainPartitionedConfigsByPair[pair] else null)
                ?: index.partitionedConfigsByPair[pair]
                ?: index.partitionConfigs(acc.configs)
            ModuleCouplingSummary(
                fromModule = pair.first,
                toModule = pair.second,
                configs = acc.configs.sorted(),
                taskEdgeCount = acc.taskEdgeCount,
                observedEdgeCount = acc.observedEdgeCount,
                declaredEdgeCount = acc.declaredEdgeCount,
                inferredEdgeCount = acc.inferredEdgeCount,
                primaryConfigs = partitioned.primaryConfigs,
                secondaryConfigs = partitioned.secondaryConfigs,
                isDirect = isDirect,
                transitiveVia = transitiveVia,
                taskBridges = acc.taskBridges.sortedWith(taskBridgeComparator)
            )
        }.sortedWith(
            compareByDescending<ModuleCouplingSummary> { it.taskEdgeCount }
                .thenBy { it.fromModule }
                .thenBy { it.toModule }
        )

        val scopesIncluded = if (filterMainOnly) setOf(DependencyScope.MAIN) else DependencyScope.entries.toSet()
        val disclosedScopeCounts = if (filterMainOnly) index.nonMainScopeEdgeCounts else emptyMap()
        return ModulesReport(
            rootProject = snapshot.rootProject,
            totalModules = moduleSummaries.size,
            totalTasks = snapshot.nodes.size,
            modules = moduleSummaries,
            couplings = couplings,
            activeVariant = index.activeVariant,
            scopesIncluded = scopesIncluded,
            hiddenNonMainModulePairs = if (filterMainOnly) undisclosedOnlyPairsCount else 0,
            hiddenScopeCounts = disclosedScopeCounts,
            moduleCycles = ModuleGraphAlgorithms.findModuleCycles(directAdj)
        )
    }
}
