package dev.gwire.core.analysis.rules

import dev.gwire.core.model.DependencyScope
import dev.gwire.core.model.ModuleDependencyEdge

/**
 * Pure structured classifier mapping Gradle configuration names to typed [DependencyScope]s using
 * explicit declarative mappings and AGP variant/source-set/role suffix grammar (no bare substring checks).
 */
object DependencyScopeClassifier {
    private val exactDeclarativeMap: Map<String, DependencyScope> = mapOf(
        "api" to DependencyScope.MAIN,
        "implementation" to DependencyScope.MAIN,
        "compileOnly" to DependencyScope.MAIN,
        "compileOnlyApi" to DependencyScope.MAIN,
        "runtimeOnly" to DependencyScope.MAIN,
        "compileClasspath" to DependencyScope.MAIN,
        "runtimeClasspath" to DependencyScope.MAIN,
        "apiElements" to DependencyScope.MAIN,
        "runtimeElements" to DependencyScope.MAIN,
        "ksp" to DependencyScope.MAIN,
        "kapt" to DependencyScope.MAIN,
        "annotationProcessor" to DependencyScope.MAIN,
        "baselineProfile" to DependencyScope.MAIN,
        "coreLibraryDesugaring" to DependencyScope.MAIN,
        "testedApks" to DependencyScope.MAIN,
        "testApi" to DependencyScope.TEST,
        "testImplementation" to DependencyScope.TEST,
        "testCompileOnly" to DependencyScope.TEST,
        "testRuntimeOnly" to DependencyScope.TEST,
        "testCompileClasspath" to DependencyScope.TEST,
        "testRuntimeClasspath" to DependencyScope.TEST,
        "testApiElements" to DependencyScope.TEST,
        "testRuntimeElements" to DependencyScope.TEST,
        "kspTest" to DependencyScope.TEST,
        "kaptTest" to DependencyScope.TEST,
        "testAnnotationProcessor" to DependencyScope.TEST,
        "androidTestApi" to DependencyScope.ANDROID_TEST,
        "androidTestImplementation" to DependencyScope.ANDROID_TEST,
        "androidTestCompileOnly" to DependencyScope.ANDROID_TEST,
        "androidTestRuntimeOnly" to DependencyScope.ANDROID_TEST,
        "androidTestCompileClasspath" to DependencyScope.ANDROID_TEST,
        "androidTestRuntimeClasspath" to DependencyScope.ANDROID_TEST,
        "androidTestUtil" to DependencyScope.ANDROID_TEST,
        "kspAndroidTest" to DependencyScope.ANDROID_TEST,
        "kaptAndroidTest" to DependencyScope.ANDROID_TEST,
        "androidTestAnnotationProcessor" to DependencyScope.ANDROID_TEST,
        "lintChecks" to DependencyScope.LINT,
        "lintPublish" to DependencyScope.LINT,
        "lintChecksClasspath" to DependencyScope.LINT,
        "lintClassPath" to DependencyScope.LINT
    )

    private val lintSuffixes: List<List<String>> = listOf(
        listOf("Lint", "Checks", "Classpath"),
        listOf("Lint", "Class", "Path"),
        listOf("Lint", "Checks"),
        listOf("Lint", "Publish")
    )

    private val mainRoleSuffixes: List<List<String>> = listOf(
        listOf("Compile", "Classpath"),
        listOf("Runtime", "Classpath"),
        listOf("Compile", "Elements"),
        listOf("Runtime", "Elements"),
        listOf("Api", "Elements"),
        listOf("Compile", "Only", "Api"),
        listOf("Compile", "Only"),
        listOf("Runtime", "Only"),
        listOf("Implementation"),
        listOf("Api"),
        listOf("Baseline", "Profile"),
        listOf("Tested", "Apks"),
        listOf("Annotation", "Processor"),
        listOf("Core", "Library", "Desugaring"),
        listOf("Metadata")
    )

    private val mainProcessorPrefixes = setOf("ksp", "kapt")

    fun classify(configName: String): DependencyScope {
        exactDeclarativeMap[configName]?.let { return it }
        if (configName.isBlank()) return DependencyScope.UNKNOWN

        val tokens = tokenizeCamelCase(configName)
        if (tokens.isEmpty()) return DependencyScope.UNKNOWN

        if (lintSuffixes.any { endsWithTokens(tokens, it) }) {
            return DependencyScope.LINT
        }

        if (containsTokenPair(tokens, "Android", "Test") ||
            tokens.first() == "androidTest" ||
            (tokens.first() in mainProcessorPrefixes && tokens.getOrNull(1) == "Android" && tokens.getOrNull(2) == "Test")
        ) {
            return DependencyScope.ANDROID_TEST
        }

        if (containsTokenPair(tokens, "Unit", "Test") ||
            containsTokenPair(tokens, "Screenshot", "Test") ||
            containsTokenPair(tokens, "Test", "Fixtures") ||
            tokens.first() == "test" ||
            tokens.first() == "testFixtures" ||
            (tokens.first() in mainProcessorPrefixes && tokens.getOrNull(1) == "Test")
        ) {
            return DependencyScope.TEST
        }

        if (mainRoleSuffixes.any { endsWithTokens(tokens, it) } || tokens.first() in mainProcessorPrefixes) {
            return DependencyScope.MAIN
        }

        return DependencyScope.UNKNOWN
    }

    fun effectiveScope(edge: ModuleDependencyEdge): DependencyScope =
        if (edge.scope != DependencyScope.UNKNOWN) edge.scope else classify(edge.configName)

    fun isTestRootRequest(requestedTasks: List<String>): Boolean {
        return requestedTasks.any { taskPath ->
            val taskName = taskPath.substringAfterLast(':')
            val tokens = tokenizeCamelCase(taskName)
            val first = tokens.firstOrNull()
            first == "test" ||
                first == "connected" ||
                containsTokenPair(tokens, "Unit", "Test") ||
                containsTokenPair(tokens, "Android", "Test") ||
                containsTokenPair(tokens, "Screenshot", "Test")
        }
    }

    internal fun tokenizeCamelCase(value: String): List<String> {
        val tokens = ArrayList<String>(6)
        val current = StringBuilder()
        for (ch in value) {
            if (!ch.isLetterOrDigit()) {
                if (current.isNotEmpty()) {
                    tokens.add(current.toString())
                    current.setLength(0)
                }
                continue
            }
            if (ch.isUpperCase() && current.isNotEmpty()) {
                tokens.add(current.toString())
                current.setLength(0)
            }
            current.append(ch)
        }
        if (current.isNotEmpty()) {
            tokens.add(current.toString())
        }
        return tokens
    }

    private fun endsWithTokens(tokens: List<String>, suffix: List<String>): Boolean {
        if (tokens.size < suffix.size) return false
        val offset = tokens.size - suffix.size
        for (i in suffix.indices) {
            if (tokens[offset + i] != suffix[i]) return false
        }
        return true
    }

    private fun containsTokenPair(tokens: List<String>, first: String, second: String): Boolean {
        for (i in 0 until tokens.size - 1) {
            if (tokens[i].equals(first, ignoreCase = true) && tokens[i + 1].equals(second, ignoreCase = true)) {
                return true
            }
        }
        return false
    }
}
