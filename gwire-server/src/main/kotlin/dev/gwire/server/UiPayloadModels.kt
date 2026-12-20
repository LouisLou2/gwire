package dev.gwire.server

import dev.gwire.core.analysis.graph.CouplingKind
import dev.gwire.core.analysis.graph.DependencyChain
import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.graph.HotspotAnalyzer
import dev.gwire.core.analysis.graph.HotspotsReport
import dev.gwire.core.analysis.graph.ModuleAnalyzer
import dev.gwire.core.analysis.graph.ModuleCouplingSummary
import dev.gwire.core.analysis.graph.ModulesReport
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.TaskGraphSnapshot
import dev.gwire.core.trace.model.TraceListEntry
import kotlinx.serialization.Serializable

@Serializable
data class UiTaskEdgeBridge(
    val from: String,
    val to: String,
    val fromModule: String,
    val toModule: String,
    val type: EdgeType,
    val provenance: EdgeProvenance,
    val configName: String? = null,
    val isCrossModule: Boolean,
    val isDirectModuleDep: Boolean,
    val couplingKind: CouplingKind = if (isDirectModuleDep) CouplingKind.DIRECT else CouplingKind.TRANSITIVE,
    val transitiveVia: List<String> = emptyList(),
    val primaryConfigs: List<String> = emptyList(),
    val secondaryConfigs: List<String> = emptyList()
)

@Serializable
data class UiSnapshotPayload(
    val snapshotHash: String,
    val snapshot: TaskGraphSnapshot,
    val modules: ModulesReport,
    val hotspots: HotspotsReport,
    val longestDependencyChain: DependencyChain = hotspots.longestChain,
    val taskEdgeBridges: List<UiTaskEdgeBridge> = emptyList(),
    val traces: List<UiTraceRef> = emptyList(),
    val capabilities: Map<RunCapability, CapabilityStatus> = emptyMap()
)

@Serializable
data class UiTracesPayload(
    val activeSnapshotHash: String,
    val traces: List<TraceListEntry>
)

@Serializable
data class UiStatusPayload(
    val stale: Boolean,
    val currentHash: String,
    val snapshotHash: String,
    val refreshing: Boolean
)

@Serializable
data class UiSnapshotsPayload(
    val activeSnapshotHash: String,
    val snapshots: List<UiSnapshotMeta>
)

@Serializable
data class UiErrorPayload(
    val error: String
)

internal object UiPayloadBuilder {
    fun build(
        snapshotHash: String,
        index: GraphIndex,
        traces: List<UiTraceRef> = emptyList()
    ): UiSnapshotPayload {
        val snapshot = index.snapshot
        val modules = ModuleAnalyzer.analyze(index)
        val hotspots = HotspotAnalyzer.analyze(index, top = Int.MAX_VALUE)

        val couplingByPair = HashMap<Pair<String, String>, ModuleCouplingSummary>(modules.couplings.size * 2)
        for (coupling in modules.couplings) {
            couplingByPair[coupling.fromModule to coupling.toModule] = coupling
        }

        val taskEdgeBridges = ArrayList<UiTaskEdgeBridge>(snapshot.edges.size)
        for ((from, to, type, provenance, configName, isCrossModule) in snapshot.edges) {
            val fromModule = index.moduleOf(from)
            val toModule = index.moduleOf(to)
            val coupling = if (fromModule != toModule) couplingByPair[fromModule to toModule] else null
            val isDirect = coupling?.isDirect ?: true
            taskEdgeBridges.add(
                UiTaskEdgeBridge(
                    from = from,
                    to = to,
                    fromModule = fromModule,
                    toModule = toModule,
                    type = type,
                    provenance = provenance,
                    configName = configName,
                    isCrossModule = isCrossModule,
                    isDirectModuleDep = isDirect,
                    couplingKind = if (isDirect) CouplingKind.DIRECT else CouplingKind.TRANSITIVE,
                    transitiveVia = coupling?.transitiveVia.orEmpty(),
                    primaryConfigs = coupling?.primaryConfigs ?: listOfNotNull(configName),
                    secondaryConfigs = coupling?.secondaryConfigs.orEmpty()
                )
            )
        }

        return UiSnapshotPayload(
            snapshotHash = snapshotHash,
            snapshot = snapshot,
            modules = modules,
            hotspots = hotspots,
            longestDependencyChain = hotspots.longestChain,
            taskEdgeBridges = taskEdgeBridges,
            traces = traces,
            capabilities = RunCapabilitiesEvaluator.evaluate(snapshot, hasExecutionTraces = traces.isNotEmpty())
        )
    }
}
