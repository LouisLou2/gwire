package dev.gwire.core.locator

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class SourceLocationStatus {
    @SerialName("FOUND_DIRECT")
    FOUND_DIRECT,

    @SerialName("FOUND_IN_CONVENTION_PLUGIN")
    FOUND_IN_CONVENTION_PLUGIN,

    @SerialName("DECLARED_VIA_CONVENTION_OR_EXTERNAL")
    DECLARED_VIA_CONVENTION_OR_EXTERNAL,

    @SerialName("BUILD_FILE_NOT_FOUND")
    BUILD_FILE_NOT_FOUND
}

@Serializable
data class SourceMatch(
    val filePath: String,
    val absoluteFilePath: String? = null,
    val lineNumber: Int,
    val snippet: String,
    val conventionPluginName: String? = null
)

@Serializable
data class SourceLocationResult(
    val fromModule: String,
    val toModule: String,
    val status: SourceLocationStatus,
    val buildFilePath: String? = null,
    val absoluteFilePath: String? = null,
    val lineNumber: Int? = null,
    val snippet: String? = null,
    val matches: List<SourceMatch> = emptyList(),
    val conventionPlugins: List<String> = emptyList()
)
