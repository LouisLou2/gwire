package dev.gwire.core.analysis.health

import dev.gwire.core.analysis.query.PathStep
import dev.gwire.core.analysis.rules.PluginOwner
import dev.gwire.core.model.ConfigurationAvoidanceSummary
import dev.gwire.core.model.DependencyScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class LayerObservationKind {
    @SerialName("CORE_TO_FEATURE")
    CORE_TO_FEATURE,

    @SerialName("FEATURE_IMPL_TO_FEATURE_IMPL")
    FEATURE_IMPL_TO_FEATURE_IMPL
}

@Serializable
enum class WiringOrigin {
    @SerialName("TOOL_WIRED")
    TOOL_WIRED,

    @SerialName("THIRD_PARTY")
    THIRD_PARTY,

    @SerialName("PROJECT_AUTHORED")
    PROJECT_AUTHORED
}

@Serializable
data class ApiExposureEntry(
    val fromModule: String,
    val toModule: String,
    val apiConfigs: List<String>,
    val downstreamTransitiveConsumers: List<String>,
    val transitiveTaskEdgeCount: Int
)

@Serializable
data class ModuleFootprintEntry(
    val module: String,
    val impactedModuleCount: Int,
    val impactedTaskCount: Int,
    val observedTaskCount: Int,
    val inferredTaskCount: Int,
    val impactedModulePercent: Double,
    val impactedTaskPercent: Double
)

@Serializable
data class PluginFootprintEntry(
    val pluginClass: String,
    val displayName: String,
    val owner: PluginOwner,
    val isCompilerPlugin: Boolean,
    val moduleCount: Int,
    val taskCount: Int,
    val modules: List<String>
)

@Serializable
data class ExplicitDependsEntry(
    val step: PathStep,
    val origin: WiringOrigin,
    val fromTaskType: String,
    val toTaskType: String
)

@Serializable
data class ExplicitDependsSummary(
    val totalCount: Int,
    val projectAuthoredCount: Int,
    val thirdPartyCount: Int,
    val toolWiredCount: Int,
    val entries: List<ExplicitDependsEntry>
)

@Serializable
data class LayerObservation(
    val kind: LayerObservationKind,
    val fromModule: String,
    val toModule: String,
    val primaryConfigs: List<String>,
    val taskEdgeCount: Int
)

@Serializable
data class HealthReport(
    val rootProject: String,
    val totalModules: Int,
    val totalEvaluatedProjects: Int = totalModules,
    val totalTasks: Int,
    val activeVariant: String? = null,
    val hiddenNonMainModulePairs: Int = 0,
    val hiddenScopeCounts: Map<DependencyScope, Int> = emptyMap(),
    val moduleCycles: List<List<String>> = emptyList(),
    val apiExposures: List<ApiExposureEntry>,
    val blastRadiusFootprint: List<ModuleFootprintEntry>,
    val pluginFootprint: List<PluginFootprintEntry> = emptyList(),
    val explicitDependsSummary: ExplicitDependsSummary = ExplicitDependsSummary(0, 0, 0, 0, emptyList()),
    val layerObservations: List<LayerObservation> = emptyList(),
    val configurationAvoidance: ConfigurationAvoidanceSummary? = null
)
