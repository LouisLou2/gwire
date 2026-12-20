package dev.gwire.core.analysis.health

import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.graph.ModuleCouplingSummary
import dev.gwire.core.analysis.query.BlastGranularity
import dev.gwire.core.analysis.query.BlastRadiusAnalyzer
import dev.gwire.core.analysis.rules.PluginAttributor
import dev.gwire.core.analysis.rules.PluginOwner
import dev.gwire.core.analysis.rules.PluginTier
import kotlin.math.roundToInt

/**
 * Pure helpers for module blast-radius ranking, active-module processor/plugin footprints,
 * and opt-in namespace layer observations used by [HealthAnalyzer].
 */
internal object HealthFootprints {
    fun computeBlastRadiusFootprint(index: GraphIndex): List<ModuleFootprintEntry> {
        val totalModules = index.activeModules.size
        val totalTasks = index.snapshot.nodes.size
        val entries = ArrayList<ModuleFootprintEntry>(totalModules)

        for (module in index.activeModules) {
            val blast = BlastRadiusAnalyzer.analyze(index, module, BlastGranularity.MODULE)
            entries.add(
                ModuleFootprintEntry(
                    module = module,
                    impactedModuleCount = blast.impactedModules.size,
                    impactedTaskCount = blast.totalImpactedTasks,
                    observedTaskCount = blast.observedImpactedTasks.size,
                    inferredTaskCount = blast.inferredImpactedTasks.size,
                    impactedModulePercent = roundPercent(blast.impactedModules.size, totalModules),
                    impactedTaskPercent = roundPercent(blast.totalImpactedTasks, totalTasks)
                )
            )
        }
        entries.sortWith(
            compareByDescending<ModuleFootprintEntry> { it.impactedModuleCount }
                .thenByDescending { it.impactedTaskCount }
                .thenBy { it.module }
        )
        return entries
    }

    fun computeDynamicPluginFootprint(index: GraphIndex): List<PluginFootprintEntry> {
        val modulesByPlugin = HashMap<String, LinkedHashSet<String>>()
        val ownerByPlugin = HashMap<String, PluginOwner>()
        val tasksByPlugin = HashMap<String, Int>()

        for (module in index.activeModules) {
            for (rawPlugin in index.snapshot.modulePlugins[module].orEmpty()) {
                val classified = PluginAttributor.classifyPlugin(rawPlugin)
                if (classified.tier != PluginTier.PRIMARY) continue
                val cleaned = rawPlugin.removeSuffix("_Decorated")
                modulesByPlugin.getOrPut(cleaned) { LinkedHashSet() }.add(module)
                ownerByPlugin.putIfAbsent(cleaned, classified.owner)
            }
        }

        index.snapshot.nodes.forEach { node ->
            val attr = PluginAttributor.attribute(
                node.taskType,
                index.snapshot.modulePlugins[node.module].orEmpty()
            )
            val matched = attr.matchedPlugin?.removeSuffix("_Decorated") ?: return@forEach
            if (matched in modulesByPlugin) {
                tasksByPlugin[matched] = (tasksByPlugin[matched] ?: 0) + 1
            }
        }

        val simpleNameCounts = modulesByPlugin.keys.groupingBy { it.substringAfterLast('.') }.eachCount()
        return modulesByPlugin.entries.map { (pluginClass, mods) ->
            val simple = pluginClass.substringAfterLast('.')
            val display = if ((simpleNameCounts[simple] ?: 0) > 1 && pluginClass.contains(".internal.")) {
                "$simple (internal)"
            } else {
                simple
            }
            PluginFootprintEntry(
                pluginClass = pluginClass,
                displayName = display,
                owner = ownerByPlugin[pluginClass] ?: PluginOwner.CUSTOM,
                isCompilerPlugin = PluginAttributor.isCompilerPlugin(pluginClass),
                moduleCount = mods.size,
                taskCount = tasksByPlugin[pluginClass] ?: 0,
                modules = mods.sorted()
            )
        }.sortedWith(
            compareByDescending<PluginFootprintEntry> { it.moduleCount }
                .thenByDescending { it.taskCount }
                .thenBy { it.displayName }
        )
    }

    fun computeLayerObservations(couplings: List<ModuleCouplingSummary>): List<LayerObservation> {
        val observations = ArrayList<LayerObservation>()
        couplings.forEach { coupling ->
            val kind = classifyLayerObservation(coupling.fromModule, coupling.toModule) ?: return@forEach
            observations.add(
                LayerObservation(
                    kind = kind,
                    fromModule = coupling.fromModule,
                    toModule = coupling.toModule,
                    primaryConfigs = coupling.primaryConfigs,
                    taskEdgeCount = coupling.taskEdgeCount
                )
            )
        }
        observations.sortWith(
            compareByDescending<LayerObservation> { it.taskEdgeCount }
                .thenBy { it.fromModule }
                .thenBy { it.toModule }
        )
        return observations
    }

    private fun classifyLayerObservation(fromModule: String, toModule: String): LayerObservationKind? {
        if (fromModule.startsWith(":core:") && toModule.startsWith(":feature:")) {
            return LayerObservationKind.CORE_TO_FEATURE
        }
        if (fromModule.startsWith(":feature:") && fromModule.endsWith(":impl") &&
            toModule.startsWith(":feature:") && toModule.endsWith(":impl") &&
            fromModule != toModule
        ) {
            return LayerObservationKind.FEATURE_IMPL_TO_FEATURE_IMPL
        }
        return null
    }

    private fun roundPercent(part: Int, total: Int): Double {
        if (total <= 0) return 0.0
        return ((part * 1000.0) / total).roundToInt() / 10.0
    }
}
