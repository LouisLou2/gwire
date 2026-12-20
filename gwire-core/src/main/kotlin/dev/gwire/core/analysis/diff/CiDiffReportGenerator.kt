package dev.gwire.core.analysis.diff

import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.query.BlastGranularity
import dev.gwire.core.analysis.query.BlastRadiusAnalyzer
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.ModuleDependencyEdge
import dev.gwire.core.model.TaskGraphSnapshot
import kotlinx.serialization.Serializable
import kotlin.math.abs

@Serializable
data class CiDiffThresholds(
    val minModuleDelta: Int = 0,
    val minEdgeDelta: Int = 1,
    val maxCascadingEntries: Int = 10,
    val maxCouplingRows: Int = 20,
    val maxBlastModules: Int = 10
)

@Serializable
data class BlastModuleDelta(
    val module: String,
    val baselineImpactedModules: Int,
    val currentImpactedModules: Int,
    val moduleDelta: Int,
    val baselineImpactedTasks: Int,
    val currentImpactedTasks: Int,
    val taskDelta: Int
)

@Serializable
data class CiDiffReport(
    val baselineLabel: String,
    val currentLabel: String,
    val addedModules: List<String>,
    val removedModules: List<String>,
    val modifiedModules: List<String>,
    val addedTaskCount: Int,
    val removedTaskCount: Int,
    val addedEdgeCount: Int,
    val removedEdgeCount: Int,
    val addedModuleCouplings: List<String>,
    val removedModuleCouplings: List<String>,
    val blastRadiusDeltas: List<BlastModuleDelta>,
    val cascadingEntryEdges: List<GraphEdge>,
    val totalCascadingEntryEdges: Int,
    val warnings: List<DiffWarning>,
    val hasSignificantChanges: Boolean,
    val hasRegression: Boolean,
    val hasApiExposureRegression: Boolean = false,
    val healthDelta: CiHealthDelta = CiHealthDelta(),
    val markdown: String
)

/**
 * Pure deterministic PR Markdown report generator over two [TaskGraphSnapshot]s.
 * Emits zero timestamps, zero absolute paths, and zero host/user identifiers so repeated runs are byte-identical.
 */
object CiDiffReportGenerator {
    fun generate(
        baseline: TaskGraphSnapshot,
        current: TaskGraphSnapshot,
        thresholds: CiDiffThresholds = CiDiffThresholds(),
        baselineLabel: String? = null,
        currentLabel: String? = null
    ): CiDiffReport {
        val diff = GraphDiffer.diff(baseline, current)
        val baseLabel = baselineLabel ?: deterministicLabel(baseline, "baseline")
        val currLabel = currentLabel ?: deterministicLabel(current, "current")

        val baseModules = baseline.nodes.mapTo(LinkedHashSet()) { it.module }
        val currModules = current.nodes.mapTo(LinkedHashSet()) { it.module }
        val addedModules = (currModules - baseModules).sorted()
        val removedModules = (baseModules - currModules).sorted()

        val touchedModules = LinkedHashSet<String>()
        diff.addedNodes.forEach { touchedModules += it.module }
        diff.removedNodes.forEach { touchedModules += it.module }
        diff.addedModuleEdges.forEach { touchedModules += it.fromModule; touchedModules += it.toModule }
        diff.removedModuleEdges.forEach { touchedModules += it.fromModule; touchedModules += it.toModule }
        val modifiedModules = touchedModules.filter { it in baseModules && it in currModules }.sorted()

        val addedCouplings = formatCouplingSummaries(diff.addedModuleEdges)
        val removedCouplings = formatCouplingSummaries(diff.removedModuleEdges)

        val baseIndex = GraphIndex.from(baseline)
        val currIndex = GraphIndex.from(current)
        val healthDelta = CiHealthDeltaComputer.compute(baseIndex, currIndex)
        val blastDeltasAll = (addedModules + removedModules + modifiedModules)
            .distinct()
            .mapNotNull { mod ->
                val bRes = if (mod in baseModules) BlastRadiusAnalyzer.analyze(baseIndex, mod, BlastGranularity.MODULE) else null
                val cRes = if (mod in currModules) BlastRadiusAnalyzer.analyze(currIndex, mod, BlastGranularity.MODULE) else null
                val bMod = bRes?.impactedModules?.size ?: 0
                val cMod = cRes?.impactedModules?.size ?: 0
                val bTask = bRes?.totalImpactedTasks ?: 0
                val cTask = cRes?.totalImpactedTasks ?: 0
                if (cMod == bMod && cTask == bTask) null
                else BlastModuleDelta(mod, bMod, cMod, cMod - bMod, bTask, cTask, cTask - bTask)
            }
            .sortedWith(
                compareByDescending<BlastModuleDelta> { abs(it.taskDelta) }
                    .thenByDescending { abs(it.moduleDelta) }
                    .thenBy { it.module }
            )

        val addedTaskSet = diff.addedNodes.mapTo(HashSet()) { it.path }
        val removedTaskSet = diff.removedNodes.mapTo(HashSet()) { it.path }
        val allCascading = (
            diff.addedEdges.filter { it.to in addedTaskSet && it.from !in addedTaskSet } +
                diff.removedEdges.filter { it.to in removedTaskSet && it.from !in removedTaskSet }
            ).sortedWith(GraphIndex.edgeComparator)

        val changedModuleCount = addedModules.size + removedModules.size + modifiedModules.size
        val totalEdgeDelta = diff.addedEdges.size + diff.removedEdges.size
        val hasSignificantChanges = !diff.isEmpty &&
            changedModuleCount >= thresholds.minModuleDelta &&
            totalEdgeDelta >= thresholds.minEdgeDelta

        // Only high-confidence architectural degradations fail CI by default.
        val hasRegression = healthDelta.hasHardRegression
        val hasApiExposureRegression = healthDelta.hasApiExposureRegression

        val blastBounded = blastDeltasAll.take(thresholds.maxBlastModules)
        val cascadingBounded = allCascading.take(thresholds.maxCascadingEntries)
        val markdown = CiHealthDeltaComputer.renderMarkdown(
            baseLabel = baseLabel,
            currLabel = currLabel,
            diff = diff,
            addedModules = addedModules,
            removedModules = removedModules,
            modifiedModules = modifiedModules,
            addedCouplings = addedCouplings,
            removedCouplings = removedCouplings,
            healthDelta = healthDelta,
            blastDeltas = blastBounded,
            totalBlastDeltas = blastDeltasAll.size,
            cascading = cascadingBounded,
            totalCascading = allCascading.size,
            thresholds = thresholds,
            hasSignificantChanges = hasSignificantChanges
        )

        return CiDiffReport(
            baselineLabel = baseLabel,
            currentLabel = currLabel,
            addedModules = addedModules,
            removedModules = removedModules,
            modifiedModules = modifiedModules,
            addedTaskCount = diff.addedNodes.size,
            removedTaskCount = diff.removedNodes.size,
            addedEdgeCount = diff.addedEdges.size,
            removedEdgeCount = diff.removedEdges.size,
            addedModuleCouplings = addedCouplings,
            removedModuleCouplings = removedCouplings,
            blastRadiusDeltas = blastBounded,
            cascadingEntryEdges = cascadingBounded,
            totalCascadingEntryEdges = allCascading.size,
            warnings = diff.structuredWarnings,
            hasSignificantChanges = hasSignificantChanges,
            hasRegression = hasRegression,
            hasApiExposureRegression = hasApiExposureRegression,
            healthDelta = healthDelta,
            markdown = markdown
        )
    }

    private fun deterministicLabel(snapshot: TaskGraphSnapshot, role: String): String {
        val sha = snapshot.collector?.gitShortSha?.takeIf { it.isNotBlank() }
        val roots = snapshot.requestedTasks.sorted().joinToString(" ").ifBlank { snapshot.rootProject }
        return if (sha != null) "$sha ($roots)" else "$role ($roots)"
    }

    private fun formatCouplingSummaries(edges: List<ModuleDependencyEdge>): List<String> =
        edges.groupBy { it.fromModule to it.toModule }
            .entries
            .sortedWith(compareBy({ it.key.first }, { it.key.second }))
            .map { (pair, items) ->
                val configs = items.map { it.configName }.distinct().sorted().joinToString(", ")
                "${pair.first} -> ${pair.second} ($configs)"
            }
}
