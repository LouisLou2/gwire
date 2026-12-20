package dev.gwire.core.analysis.rules

/**
 * Pure static mapper cross-referencing task types and module plugins into typed [PluginOwner] and [PluginTier].
 */
object PluginAttributor {
    internal val thirdPartyPrefixes = listOf(
        "com.google.firebase.",
        "com.google.android.gms.",
        "com.google.gms.",
        "com.diffplug.",
        "org.jetbrains.dokka.",
        "com.squareup.",
        "com.google.protobuf.",
        "com.android.tools.",
        "io.gitlab.arturbosch.detekt.",
        "dev.detekt.",
        "org.jlleitschuh.gradle.ktlint.",
        "com.apollographql."
    )

    private val compilerPluginClasses = setOf(
        "org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradleSubplugin",
        "org.jetbrains.kotlinx.serialization.gradle.SerializationGradleSubplugin"
    )

    fun attribute(taskType: String, modulePlugins: List<String>): PluginAttribution {
        val cleanPlugins = ArrayList<String>(modulePlugins.size)
        val conventionPlugins = ArrayList<String>()
        for (raw in modulePlugins) {
            val cleaned = raw.removeSuffix("_Decorated")
            cleanPlugins.add(cleaned)
            if (isConventionPlugin(cleaned)) {
                conventionPlugins.add(cleaned)
            }
        }

        return when {
            taskType.startsWith("com.android.build.") -> PluginAttribution(
                owner = PluginOwner.AGP,
                matchedPlugin = cleanPlugins.firstOrNull { it.startsWith("com.android.build.") },
                reason = "Android Gradle Plugin task type"
            )
            taskType.startsWith("org.jetbrains.kotlin.compose.") || taskType.startsWith("androidx.compose.") ->
                PluginAttribution(
                    owner = PluginOwner.COMPOSE,
                    matchedPlugin = cleanPlugins.firstOrNull { isComposePlugin(it) },
                    reason = "Compose Compiler plugin task type"
                )
            taskType.startsWith("org.jetbrains.kotlin.") -> PluginAttribution(
                owner = PluginOwner.KGP,
                matchedPlugin = cleanPlugins.firstOrNull { it.startsWith("org.jetbrains.kotlin.") },
                reason = "Kotlin Gradle Plugin task type"
            )
            taskType.startsWith("dagger.hilt.") -> PluginAttribution(
                owner = PluginOwner.HILT,
                matchedPlugin = cleanPlugins.firstOrNull { it.startsWith("dagger.hilt.") },
                reason = "Dagger Hilt task type"
            )
            taskType.startsWith("com.google.devtools.ksp.") -> PluginAttribution(
                owner = PluginOwner.KSP,
                matchedPlugin = cleanPlugins.firstOrNull { it.startsWith("com.google.devtools.ksp.") },
                reason = "Kotlin Symbol Processing task type"
            )
            else -> attributeNonVendorTask(taskType, cleanPlugins, conventionPlugins)
        }
    }

    fun classifyPlugin(rawPluginName: String): ClassifiedPlugin {
        val cleaned = rawPluginName.removeSuffix("_Decorated")
        val owner = when {
            cleaned.startsWith("org.gradle.") -> PluginOwner.GRADLE_CORE
            isConventionPlugin(cleaned) -> PluginOwner.CONVENTION
            isComposePlugin(cleaned) -> PluginOwner.COMPOSE
            cleaned.startsWith("com.android.build.") -> PluginOwner.AGP
            cleaned.startsWith("org.jetbrains.kotlin.") -> PluginOwner.KGP
            cleaned.startsWith("dagger.hilt.") -> PluginOwner.HILT
            cleaned.startsWith("com.google.devtools.ksp.") -> PluginOwner.KSP
            thirdPartyPrefixes.any { cleaned.startsWith(it) } -> PluginOwner.THIRD_PARTY
            else -> PluginOwner.CUSTOM
        }
        return ClassifiedPlugin(className = rawPluginName, owner = owner, tier = owner.tier)
    }

    fun classifyModulePlugins(modulePlugins: List<String>): TieredPlugins {
        val primary = ArrayList<ClassifiedPlugin>()
        val gradleBuiltin = ArrayList<ClassifiedPlugin>()
        for (raw in modulePlugins) {
            val classified = classifyPlugin(raw)
            if (classified.tier == PluginTier.GRADLE_BUILTIN) {
                gradleBuiltin.add(classified)
            } else {
                primary.add(classified)
            }
        }
        return TieredPlugins(primary = primary, gradleBuiltin = gradleBuiltin)
    }

    fun conventionPlugins(modulePlugins: List<String>): List<String> {
        val result = ArrayList<String>()
        for (raw in modulePlugins) {
            val cleaned = raw.removeSuffix("_Decorated")
            if (isConventionPlugin(cleaned)) {
                result.add(cleaned)
            }
        }
        return result.distinct().sorted()
    }

    fun isCompilerPlugin(rawPluginName: String): Boolean {
        val cleaned = rawPluginName.removeSuffix("_Decorated")
        if (cleaned in compilerPluginClasses) return true
        val simpleName = cleaned.substringAfterLast('.')
        return cleaned.startsWith("org.jetbrains.kotlin.compose.") ||
            simpleName.endsWith("CompilerGradleSubplugin")
    }

    private fun attributeNonVendorTask(
        taskType: String,
        cleanPlugins: List<String>,
        conventionPlugins: List<String>
    ): PluginAttribution {
        for (prefix in thirdPartyPrefixes) {
            if (taskType.startsWith(prefix)) {
                return PluginAttribution(
                    owner = PluginOwner.THIRD_PARTY,
                    matchedPlugin = cleanPlugins.firstOrNull { it.startsWith(prefix) },
                    reason = "Matched third-party plugin namespace $prefix"
                )
            }
        }

        val taskPackagePrefix = taskType.substringBeforeLast('.', "")
        if (!taskType.startsWith("org.gradle.") && taskPackagePrefix.isNotEmpty()) {
            val matchedConvention = conventionPlugins.firstOrNull { it.startsWith("$taskPackagePrefix.") }
            if (matchedConvention != null) {
                return PluginAttribution(
                    owner = PluginOwner.CONVENTION,
                    matchedPlugin = matchedConvention,
                    reason = "Task namespace matches convention plugin"
                )
            }
        } else if (taskType == "org.gradle.api.DefaultTask" &&
            conventionPlugins.isNotEmpty() &&
            cleanPlugins.none { it.startsWith("org.gradle.") }
        ) {
            return PluginAttribution(
                owner = PluginOwner.CONVENTION,
                matchedPlugin = conventionPlugins.first(),
                reason = "DefaultTask in module governed solely by convention plugin"
            )
        }

        if (taskType.startsWith("org.gradle.")) {
            return PluginAttribution(
                owner = PluginOwner.GRADLE_CORE,
                matchedPlugin = cleanPlugins.firstOrNull { it.startsWith("org.gradle.") },
                reason = "Built-in Gradle task type"
            )
        }

        return PluginAttribution(
            owner = PluginOwner.CUSTOM,
            matchedPlugin = conventionPlugins.firstOrNull(),
            reason = if (conventionPlugins.isNotEmpty()) {
                "Custom task in module with convention plugin"
            } else {
                "Custom or build-script registered task"
            }
        )
    }

    private fun isComposePlugin(cleanedPluginName: String): Boolean {
        val simpleTokens = DependencyScopeClassifier.tokenizeCamelCase(cleanedPluginName.substringAfterLast('.'))
        return (cleanedPluginName.startsWith("org.jetbrains.kotlin.compose.") ||
            cleanedPluginName.startsWith("androidx.compose.") ||
            simpleTokens.any { it.equals("Compose", ignoreCase = true) }) &&
            !isConventionPlugin(cleanedPluginName)
    }

    private fun isConventionPlugin(cleanedPluginName: String): Boolean {
        if (cleanedPluginName.contains("ConventionPlugin")) return true
        if ('.' !in cleanedPluginName && cleanedPluginName.endsWith("Plugin")) return true
        return cleanedPluginName.contains(".buildlogic.") || cleanedPluginName.contains(".build_logic.")
    }
}
