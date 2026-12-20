package dev.gwire.core.analysis.rules

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ClasspathKind {
    @SerialName("compile")
    COMPILE,

    @SerialName("runtime")
    RUNTIME
}

@Serializable
data class ParsedConfigVariant(
    val variantPrefix: String,
    val classpathKind: ClasspathKind
)

/**
 * Pure JVM specification of Law 4 (`TRANSFORM_BRIDGE`) classpath-kind, variant-alignment,
 * and consumer-role predicates.
 *
 * NOTE: The standalone Gradle init script `/gwire-extractor.init.gradle.kts` executes inside
 * the target Gradle daemon without `gwire-core.jar` on its classpath and therefore mirrors
 * these exact rules inline.
 */
object TransformBridgeRules {
    private val runtimeConsumerExtras = setOf("installdist", "disttar", "distzip", "test")

    fun extractConfigVariant(configName: String): ParsedConfigVariant? {
        return when {
            configName == "compileClasspath" -> ParsedConfigVariant("", ClasspathKind.COMPILE)
            configName == "runtimeClasspath" -> ParsedConfigVariant("", ClasspathKind.RUNTIME)
            configName == "testCompileClasspath" -> ParsedConfigVariant("test", ClasspathKind.COMPILE)
            configName == "testRuntimeClasspath" -> ParsedConfigVariant("test", ClasspathKind.RUNTIME)
            configName.endsWith("CompileClasspath") ->
                ParsedConfigVariant(configName.removeSuffix("CompileClasspath"), ClasspathKind.COMPILE)
            configName.endsWith("RuntimeClasspath") ->
                ParsedConfigVariant(configName.removeSuffix("RuntimeClasspath"), ClasspathKind.RUNTIME)
            else -> null
        }
    }

    /**
     * AGP `createFullJar*` and `bundleLibRuntimeToJar*` emit runtime jars consumed by packaging/dex/ASM
     * tasks, whereas `bundleLibCompileToJar*` feeds compile consumers; pure-JVM `jar` feeds both.
     */
    fun producerAllowsClasspathKind(producerTaskName: String, classpathKind: ClasspathKind): Boolean {
        val lower = producerTaskName.lowercase()
        if (lower.startsWith("createfulljar") || lower.startsWith("bundlelibruntimetojar")) {
            return classpathKind == ClasspathKind.RUNTIME
        }
        if (lower.startsWith("bundlelibcompiletojar")) {
            return classpathKind == ClasspathKind.COMPILE
        }
        return true
    }

    fun producerVariantMatchesConsumerVariant(producerName: String, consumerVariantLower: String): Boolean {
        val producerLower = producerName.lowercase()
        val hasDebug = producerLower.contains("debug")
        val hasRelease = producerLower.contains("release")
        val hasBenchmark = producerLower.contains("benchmark")
        val hasAndroidTest = producerLower.contains("androidtest")
        val hasUnitTest = producerLower.contains("unittest")

        if (consumerVariantLower.isEmpty()) {
            return !hasDebug && !hasRelease && !hasBenchmark && !hasAndroidTest && !hasUnitTest
        }
        if (consumerVariantLower == "test") {
            return !hasRelease && !hasAndroidTest
        }
        if (hasRelease && !consumerVariantLower.contains("release")) return false
        if (hasDebug && !consumerVariantLower.contains("debug")) return false
        if (hasBenchmark && !consumerVariantLower.contains("benchmark")) return false
        if (hasAndroidTest && !consumerVariantLower.contains("androidtest")) return false
        if (hasUnitTest && !consumerVariantLower.contains("unittest")) return false

        val capVariant = consumerVariantLower.replaceFirstChar { it.uppercase() }
        return !((hasDebug || hasRelease || hasBenchmark) &&
            !producerName.contains(capVariant) &&
            !producerLower.endsWith("debug") &&
            !producerLower.endsWith("release"))
    }

    fun isCompileLikeConsumer(taskName: String): Boolean {
        val lower = taskName.lowercase()
        val rejected = "resource" in lower || "asset" in lower || "manifest" in lower || "artprofile" in lower
        return !rejected && ((lower.startsWith("compile") &&
            (lower.endsWith("kotlin") || lower.endsWith("java") || lower.endsWith("javawithjavac"))) ||
            lower.startsWith("ksp") ||
            lower.startsWith("kapt") ||
            lower.startsWith("hiltjavacompile"))
    }

    fun isRuntimeLikeConsumer(taskName: String): Boolean {
        val lower = taskName.lowercase()
        val rejected = "resource" in lower && "javaresource" !in lower
        return !rejected && (lower.startsWith("dexbuilder") ||
            lower.startsWith("mergeprojectdex") ||
            lower.startsWith("mergelibdex") ||
            (lower.startsWith("merge") && "javaresource" in lower) ||
            (lower.startsWith("package") && "resource" !in lower) ||
            (lower.startsWith("transform") && "classeswithasm" in lower) ||
            lower.startsWith("bundlelibruntimetojar") ||
            lower.startsWith("hiltaggregatedeps") ||
            lower.startsWith("hiltsync") ||
            lower in runtimeConsumerExtras)
    }

    fun matchesConsumerTask(
        consumerTaskName: String,
        variantPrefix: String,
        classpathKind: ClasspathKind
    ): Boolean {
        val variantLower = variantPrefix.lowercase()
        val consumerLower = consumerTaskName.lowercase()
        if (variantLower.isNotEmpty() && !consumerLower.contains(variantLower)) {
            return false
        }
        if (variantLower.isEmpty() &&
            ("test" in consumerLower || "debug" in consumerLower || "release" in consumerLower)
        ) {
            return false
        }
        return when (classpathKind) {
            ClasspathKind.COMPILE -> isCompileLikeConsumer(consumerTaskName)
            ClasspathKind.RUNTIME -> isRuntimeLikeConsumer(consumerTaskName)
        }
    }
}
