package dev.gwire.core.analysis.health

import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.graph.ModuleAnalyzer
import dev.gwire.core.analysis.graph.ModuleCouplingSummary
import dev.gwire.core.analysis.rules.DependencyScopeClassifier
import dev.gwire.core.analysis.rules.PluginAttributor
import dev.gwire.core.model.DependencyScope
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.TaskGraphSnapshot

/**
 * Pure static architecture diagnostic analyzer producing factual, scope-disclosed metrics
 * across module API exposure, blast-radius footprint, active plugin inventory, EXPLICIT_DEPENDS origin,
 * module cycles, and configuration avoidance without magic severity thresholds or filesystem I/O.
 */
object HealthAnalyzer {
    private val toolTaskPrefixes = listOf(
        "com.android.build.",
        "org.jetbrains.kotlin.",
        "com.google.devtools.ksp.",
        "dagger.hilt."
    )

    fun analyze(
        snapshot: TaskGraphSnapshot,
        includeAllScopes: Boolean = false,
        includeLayerObservations: Boolean = false
    ): HealthReport = analyze(GraphIndex.from(snapshot), includeAllScopes, includeLayerObservations)

    fun analyze(
        index: GraphIndex,
        includeAllScopes: Boolean = false,
        includeLayerObservations: Boolean = false
    ): HealthReport {
        val modulesReport = ModuleAnalyzer.analyze(index, includeAllScopes)
        val explicitSummary = computeExplicitDepends(index)
        return HealthReport(
            rootProject = index.snapshot.rootProject,
            totalModules = modulesReport.totalModules,
            totalEvaluatedProjects = index.snapshot.modulePlugins.size.coerceAtLeast(modulesReport.totalModules),
            totalTasks = modulesReport.totalTasks,
            activeVariant = index.activeVariant,
            hiddenNonMainModulePairs = modulesReport.hiddenNonMainModulePairs,
            hiddenScopeCounts = modulesReport.hiddenScopeCounts,
            moduleCycles = modulesReport.moduleCycles,
            apiExposures = computeApiExposures(index, modulesReport.couplings, includeAllScopes),
            blastRadiusFootprint = HealthFootprints.computeBlastRadiusFootprint(index),
            pluginFootprint = HealthFootprints.computeDynamicPluginFootprint(index),
            explicitDependsSummary = explicitSummary,
            layerObservations = if (includeLayerObservations) {
                HealthFootprints.computeLayerObservations(modulesReport.couplings)
            } else {
                emptyList()
            },
            configurationAvoidance = index.snapshot.configurationAvoidance
        )
    }

    internal fun classifyWiringOrigin(fromTaskType: String, toTaskType: String): WiringOrigin {
        val fromKind = classifyEndpointOrigin(fromTaskType)
        val toKind = classifyEndpointOrigin(toTaskType)
        return when {
            fromKind == WiringOrigin.PROJECT_AUTHORED || toKind == WiringOrigin.PROJECT_AUTHORED ->
                WiringOrigin.PROJECT_AUTHORED
            fromKind == WiringOrigin.THIRD_PARTY || toKind == WiringOrigin.THIRD_PARTY ->
                WiringOrigin.THIRD_PARTY
            else -> WiringOrigin.TOOL_WIRED
        }
    }

    private fun classifyEndpointOrigin(taskType: String): WiringOrigin {
        if (taskType == "org.gradle.api.DefaultTask") return WiringOrigin.PROJECT_AUTHORED
        if (toolTaskPrefixes.any { taskType.startsWith(it) } || taskType.startsWith("org.gradle.api.tasks.")) {
            return WiringOrigin.TOOL_WIRED
        }
        if (PluginAttributor.thirdPartyPrefixes.any { taskType.startsWith(it) }) {
            return WiringOrigin.THIRD_PARTY
        }
        return WiringOrigin.PROJECT_AUTHORED
    }

    private fun computeApiExposures(
        index: GraphIndex,
        couplings: List<ModuleCouplingSummary>,
        includeAllScopes: Boolean
    ): List<ApiExposureEntry> {
        val filterMainOnly = !includeAllScopes && !index.isTestRootRequest
        val apiConfigsByPair = HashMap<Pair<String, String>, LinkedHashSet<String>>()
        for (me in index.snapshot.moduleEdges) {
            if (me.fromModule == me.toModule) continue
            if (filterMainOnly && DependencyScopeClassifier.effectiveScope(me) != DependencyScope.MAIN) continue
            if (!isApiExposureConfig(me.configName)) continue
            apiConfigsByPair.getOrPut(me.fromModule to me.toModule) { LinkedHashSet() }.add(me.configName)
        }

        val entries = ArrayList<ApiExposureEntry>()
        for ((pair, apiConfigs) in apiConfigsByPair) {
            val (exposingMod, targetMod) = pair
            val downstreamConsumers = LinkedHashSet<String>()
            var transitiveEdges = 0
            couplings.forEach { coupling ->
                if (!coupling.isDirect &&
                    coupling.toModule == targetMod &&
                    exposingMod in coupling.transitiveVia
                ) {
                    downstreamConsumers.add(coupling.fromModule)
                    transitiveEdges += coupling.taskEdgeCount
                }
            }
            if (downstreamConsumers.isNotEmpty()) {
                entries.add(
                    ApiExposureEntry(
                        fromModule = exposingMod,
                        toModule = targetMod,
                        apiConfigs = apiConfigs.sorted(),
                        downstreamTransitiveConsumers = downstreamConsumers.sorted(),
                        transitiveTaskEdgeCount = transitiveEdges
                    )
                )
            }
        }
        entries.sortWith(
            compareByDescending<ApiExposureEntry> { it.transitiveTaskEdgeCount }
                .thenBy { it.fromModule }
                .thenBy { it.toModule }
        )
        return entries
    }

    private fun isApiExposureConfig(configName: String): Boolean {
        val tokens = DependencyScopeClassifier.tokenizeCamelCase(configName)
        return tokens.isNotEmpty() &&
            (configName == "api" || (tokens.last() == "Api" && !tokens.any { it.equals("Test", ignoreCase = true) || it.equals("Lint", ignoreCase = true) }))
    }

    private fun computeExplicitDepends(index: GraphIndex): ExplicitDependsSummary {
        val edges = index.snapshot.edges
            .filter { it.isCrossModule && it.type == EdgeType.EXPLICIT_DEPENDS }
            .sortedWith(GraphIndex.edgeComparator)
        var authored = 0
        var thirdParty = 0
        var toolWired = 0
        val entries = edges.map { edge ->
            val fromType = index.nodeByPath[edge.from]?.taskType ?: "Unknown"
            val toType = index.nodeByPath[edge.to]?.taskType ?: "Unknown"
            val origin = classifyWiringOrigin(fromType, toType)
            when (origin) {
                WiringOrigin.PROJECT_AUTHORED -> authored++
                WiringOrigin.THIRD_PARTY -> thirdParty++
                WiringOrigin.TOOL_WIRED -> toolWired++
            }
            ExplicitDependsEntry(
                step = index.attributeEdge(edge),
                origin = origin,
                fromTaskType = fromType,
                toTaskType = toType
            )
        }
        return ExplicitDependsSummary(
            totalCount = entries.size,
            projectAuthoredCount = authored,
            thirdPartyCount = thirdParty,
            toolWiredCount = toolWired,
            entries = entries
        )
    }
}
