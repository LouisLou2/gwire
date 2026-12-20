package dev.gwire.core.analysis.rules

import kotlinx.serialization.Serializable

@Serializable
data class PartitionedConfigs(
    val primaryConfigs: List<String>,
    val secondaryConfigs: List<String>
)

/**
 * Pure helper for inferring the active Gradle variant from requested tasks and partitioning
 * raw configuration names into primary signal vs. secondary noise.
 */
object ConfigurationFilter {
    private val directDeclarationOrder = listOf("api", "implementation", "compileOnly", "runtimeOnly")
    private val directDeclarationSet = directDeclarationOrder.toSet()

    private val jvmPrimaryExtras = setOf(
        "compileClasspath",
        "runtimeClasspath",
        "apiElements",
        "runtimeElements"
    )

    private val taskActionPrefixes = listOf(
        "assemble",
        "bundle",
        "package",
        "install",
        "compile",
        "connected",
        "lint",
        "check",
        "test",
        "merge",
        "create",
        "dexBuilder"
    )

    private val taskArtifactSuffixes = listOf(
        "JavaWithJavac",
        "AndroidTest",
        "UnitTest",
        "Kotlin",
        "Sources",
        "Java",
        "Apk",
        "Aab"
    )

    private val buildTypeTokens = listOf("Debug", "Release", "Benchmark", "Staging", "Beta")

    private val secondaryExclusionTokens = listOf(
        "unittest",
        "androidtest",
        "screenshottest",
        "lint",
        "testfixtures",
        "annotationprocessor",
        "kapt",
        "ksp",
        "metadata"
    )

    fun inferActiveVariantPrefix(requestedTasks: List<String>): String? {
        val inferred = LinkedHashSet<String>()
        for (taskPath in requestedTasks) {
            val variant = extractVariantFromTask(taskPath)
            if (variant != null) {
                inferred.add(variant)
            }
        }
        return if (inferred.size == 1) inferred.first() else null
    }

    fun partition(configs: Collection<String>, activeVariantPrefix: String?): PartitionedConfigs {
        val uniqueConfigs = LinkedHashSet<String>(configs.size)
        for (cfg in configs) {
            if (cfg.isNotBlank()) {
                uniqueConfigs.add(cfg)
            }
        }

        val primaryDirect = ArrayList<String>()
        val primaryVariant = ArrayList<String>()
        val secondary = ArrayList<String>()

        for (cfg in uniqueConfigs) {
            when {
                cfg in directDeclarationSet -> primaryDirect.add(cfg)
                isPrimaryContextualConfig(cfg, activeVariantPrefix) -> primaryVariant.add(cfg)
                else -> secondary.add(cfg)
            }
        }

        primaryDirect.sortBy { directDeclarationOrder.indexOf(it) }
        primaryVariant.sort()
        secondary.sort()

        val primary = ArrayList<String>(primaryDirect.size + primaryVariant.size)
        primary.addAll(primaryDirect)
        primary.addAll(primaryVariant)

        return PartitionedConfigs(
            primaryConfigs = primary,
            secondaryConfigs = secondary
        )
    }

    private fun isPrimaryContextualConfig(config: String, activeVariantPrefix: String?): Boolean {
        if (activeVariantPrefix == null) {
            return config in jvmPrimaryExtras
        }
        if (!config.startsWith(activeVariantPrefix)) {
            return false
        }
        if (config.length > activeVariantPrefix.length && !config[activeVariantPrefix.length].isUpperCase()) {
            return false
        }
        val suffixLower = config.substring(activeVariantPrefix.length).lowercase()
        for (token in secondaryExclusionTokens) {
            if (token in suffixLower) {
                return false
            }
        }
        return true
    }

    private fun extractVariantFromTask(taskPath: String): String? {
        var name = taskPath.substringAfterLast(':')
        for (prefix in taskActionPrefixes) {
            if (name.startsWith(prefix) && name.length > prefix.length && name[prefix.length].isUpperCase()) {
                name = name.substring(prefix.length)
                break
            }
        }
        for (suffix in taskArtifactSuffixes) {
            if (name.endsWith(suffix) && name.length > suffix.length) {
                name = name.substring(0, name.length - suffix.length)
                break
            }
        }
        if (name.isEmpty() || !name[0].isUpperCase()) {
            return null
        }
        var hasBuildType = false
        for (token in buildTypeTokens) {
            if (token in name) {
                hasBuildType = true
                break
            }
        }
        if (!hasBuildType) {
            return null
        }
        return name.replaceFirstChar { it.lowercase() }
    }
}
