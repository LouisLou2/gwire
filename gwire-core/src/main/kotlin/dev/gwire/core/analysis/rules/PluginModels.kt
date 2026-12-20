package dev.gwire.core.analysis.rules

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class PluginTier {
    @SerialName("primary")
    PRIMARY,

    @SerialName("gradle_builtin")
    GRADLE_BUILTIN
}

@Serializable
enum class PluginOwner(val displayName: String, val tier: PluginTier) {
    @SerialName("AGP")
    AGP("AGP", PluginTier.PRIMARY),

    @SerialName("KGP")
    KGP("KGP", PluginTier.PRIMARY),

    @SerialName("Compose")
    COMPOSE("Compose", PluginTier.PRIMARY),

    @SerialName("Hilt Plugin")
    HILT("Hilt Plugin", PluginTier.PRIMARY),

    @SerialName("KSP Plugin")
    KSP("KSP Plugin", PluginTier.PRIMARY),

    @SerialName("Third-Party Plugin")
    THIRD_PARTY("Third-Party Plugin", PluginTier.PRIMARY),

    @SerialName("Convention Plugin")
    CONVENTION("Convention Plugin", PluginTier.PRIMARY),

    @SerialName("Gradle Core")
    GRADLE_CORE("Gradle Core", PluginTier.GRADLE_BUILTIN),

    @SerialName("Custom Task")
    CUSTOM("Custom Task", PluginTier.PRIMARY)
}

@Serializable
data class PluginAttribution(
    val owner: PluginOwner,
    val tier: PluginTier = owner.tier,
    val matchedPlugin: String? = null,
    val reason: String
)

@Serializable
data class ClassifiedPlugin(
    val className: String,
    val owner: PluginOwner,
    val tier: PluginTier
)

@Serializable
data class TieredPlugins(
    val primary: List<ClassifiedPlugin>,
    val gradleBuiltin: List<ClassifiedPlugin>
)
