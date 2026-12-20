package dev.gwire.core.analysis.graph

import dev.gwire.core.analysis.rules.TieredPlugins
import dev.gwire.core.model.DependencyScope
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class CouplingKind {
    @SerialName("direct")
    DIRECT,

    @SerialName("transitive")
    TRANSITIVE
}

@Serializable
data class TaskBridgeEdge(
    val from: String,
    val to: String,
    val type: EdgeType,
    val provenance: EdgeProvenance,
    val configName: String? = null
)

@Serializable
data class ModuleCouplingSummary(
    val fromModule: String,
    val toModule: String,
    val configs: List<String>,
    val taskEdgeCount: Int,
    val observedEdgeCount: Int,
    val declaredEdgeCount: Int,
    val inferredEdgeCount: Int,
    val primaryConfigs: List<String> = emptyList(),
    val secondaryConfigs: List<String> = emptyList(),
    val isDirect: Boolean = true,
    val couplingKind: CouplingKind = if (isDirect) CouplingKind.DIRECT else CouplingKind.TRANSITIVE,
    val transitiveVia: List<String> = emptyList(),
    val taskBridges: List<TaskBridgeEdge> = emptyList()
)

@Serializable
data class ModuleSummary(
    val module: String,
    val taskCount: Int,
    val fanInModules: Int,
    val fanOutModules: Int,
    val taskFanIn: Int,
    val taskFanOut: Int,
    val plugins: List<String>,
    val tieredPlugins: TieredPlugins = TieredPlugins(emptyList(), emptyList()),
    val entryRoots: List<String> = emptyList(),
    val exportedSurface: List<String> = emptyList()
)

@Serializable
data class ModulesReport(
    val rootProject: String,
    val totalModules: Int,
    val totalTasks: Int,
    val modules: List<ModuleSummary>,
    val couplings: List<ModuleCouplingSummary>,
    val activeVariant: String? = null,
    val scopesIncluded: Set<DependencyScope> = setOf(DependencyScope.MAIN),
    val hiddenNonMainModulePairs: Int = 0,
    val hiddenScopeCounts: Map<DependencyScope, Int> = emptyMap(),
    val moduleCycles: List<List<String>> = emptyList()
)
