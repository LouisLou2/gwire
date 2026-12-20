package dev.gwire.core.analysis.query

import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.GraphEdge
import kotlinx.serialization.Serializable

@Serializable
data class PathStep(
    val edge: GraphEdge,
    val moduleConfigs: List<String> = emptyList(),
    val primaryConfigs: List<String> = emptyList(),
    val secondaryConfigs: List<String> = emptyList(),
    val couplingRelationNote: String? = null
)

@Serializable
data class ModuleHop(
    val fromModule: String,
    val toModule: String,
    val edgeType: EdgeType,
    val provenance: EdgeProvenance,
    val primaryConfigs: List<String> = emptyList(),
    val secondaryConfigs: List<String> = emptyList()
)

@Serializable
data class ProjectedModulePath(
    val modules: List<String>,
    val hops: List<ModuleHop>
)

@Serializable
data class WhyResult(
    val targetTask: String,
    val targetExists: Boolean,
    val isRequestedRoot: Boolean,
    val paths: List<List<PathStep>>,
    val modulePaths: List<ProjectedModulePath> = emptyList(),
    val suggestions: List<String> = emptyList()
)

@Serializable
enum class PathEndpointKind {
    TASK,
    MODULE,
    ROOTS,
    UNKNOWN
}

@Serializable
data class PathQueryResult(
    val from: String?,
    val to: String,
    val fromKind: PathEndpointKind,
    val toKind: PathEndpointKind,
    val fromExists: Boolean,
    val toExists: Boolean,
    val paths: List<List<PathStep>>,
    val modulePaths: List<ProjectedModulePath> = emptyList(),
    val fromSuggestions: List<String> = emptyList(),
    val toSuggestions: List<String> = emptyList()
)
