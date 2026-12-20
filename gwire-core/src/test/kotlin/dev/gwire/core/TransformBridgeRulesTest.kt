package dev.gwire.core

import dev.gwire.core.analysis.rules.ClasspathKind
import dev.gwire.core.analysis.rules.ParsedConfigVariant
import dev.gwire.core.analysis.rules.TransformBridgeRules
import dev.gwire.core.collector.GradleDaemonClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TransformBridgeRulesTest {
    @Test
    fun `extractConfigVariant parses Android and pure-JVM classpaths accurately`() {
        assertEquals(
            TransformBridgeRules.extractConfigVariant("compileClasspath"),
            ParsedConfigVariant("", ClasspathKind.COMPILE)
        )
        assertEquals(
            TransformBridgeRules.extractConfigVariant("runtimeClasspath"),
            ParsedConfigVariant("", ClasspathKind.RUNTIME)
        )
        assertEquals(
            TransformBridgeRules.extractConfigVariant("testCompileClasspath"),
            ParsedConfigVariant("test", ClasspathKind.COMPILE)
        )
        assertEquals(
            TransformBridgeRules.extractConfigVariant("testRuntimeClasspath"),
            ParsedConfigVariant("test", ClasspathKind.RUNTIME)
        )
        assertEquals(
            TransformBridgeRules.extractConfigVariant("demoDebugCompileClasspath"),
            ParsedConfigVariant("demoDebug", ClasspathKind.COMPILE)
        )
        assertEquals(
            TransformBridgeRules.extractConfigVariant("demoDebugRuntimeClasspath"),
            ParsedConfigVariant("demoDebug", ClasspathKind.RUNTIME)
        )
        assertNull(TransformBridgeRules.extractConfigVariant("implementation"))
    }

    @Test
    fun `producerAllowsClasspathKind enforces AGP runtime-only and compile-only jar binding`() {
        assertTrue(TransformBridgeRules.producerAllowsClasspathKind("createFullJarDemoDebug", ClasspathKind.RUNTIME))
        assertFalse(TransformBridgeRules.producerAllowsClasspathKind("createFullJarDemoDebug", ClasspathKind.COMPILE))

        assertTrue(TransformBridgeRules.producerAllowsClasspathKind("bundleLibRuntimeToJarDemoDebug", ClasspathKind.RUNTIME))
        assertFalse(TransformBridgeRules.producerAllowsClasspathKind("bundleLibRuntimeToJarDemoDebug", ClasspathKind.COMPILE))

        assertTrue(TransformBridgeRules.producerAllowsClasspathKind("bundleLibCompileToJarDemoDebug", ClasspathKind.COMPILE))
        assertFalse(TransformBridgeRules.producerAllowsClasspathKind("bundleLibCompileToJarDemoDebug", ClasspathKind.RUNTIME))

        assertTrue(TransformBridgeRules.producerAllowsClasspathKind("jar", ClasspathKind.COMPILE))
        assertTrue(TransformBridgeRules.producerAllowsClasspathKind("jar", ClasspathKind.RUNTIME))
    }

    @Test
    fun `compile and runtime consumer predicates exclude Android resources, assets, JNI, and metadata`() {
        val compileConsumers = listOf(
            "compileDemoDebugKotlin",
            "compileDemoDebugJavaWithJavac",
            "kspDemoDebugKotlin",
            "kaptDemoDebugKotlin",
            "hiltJavaCompileDemoDebug"
        )
        for (taskName in compileConsumers) {
            assertTrue(TransformBridgeRules.isCompileLikeConsumer(taskName), "Expected compile consumer: $taskName")
            assertTrue(
                TransformBridgeRules.matchesConsumerTask(taskName, "demoDebug", ClasspathKind.COMPILE),
                "Expected demoDebug compile match: $taskName"
            )
        }

        val runtimeConsumers = listOf(
            "dexBuilderDemoDebug",
            "mergeProjectDexDemoDebug",
            "mergeLibDexDemoDebug",
            "mergeDemoDebugJavaResource",
            "packageDemoDebug",
            "transformDemoDebugClassesWithAsm",
            "bundleLibRuntimeToJarDemoDebug",
            "hiltAggregateDepsDemoDebug"
        )
        for (taskName in runtimeConsumers) {
            assertTrue(TransformBridgeRules.isRuntimeLikeConsumer(taskName), "Expected runtime consumer: $taskName")
            assertTrue(
                TransformBridgeRules.matchesConsumerTask(taskName, "demoDebug", ClasspathKind.RUNTIME),
                "Expected demoDebug runtime match: $taskName"
            )
        }

        val excludedNonBytecodeTasks = listOf(
            "mergeDemoDebugResources",
            "packageDemoDebugResources",
            "mergeDemoDebugAssets",
            "processDemoDebugMainManifest",
            "compileDemoDebugArtProfile",
            "mergeDemoDebugJniLibFolders",
            "writeDemoDebugAppMetadata",
            "extractDemoDebugAnnotations"
        )
        for (taskName in excludedNonBytecodeTasks) {
            assertFalse(TransformBridgeRules.isCompileLikeConsumer(taskName), "Excluded from compile: $taskName")
            assertFalse(TransformBridgeRules.isRuntimeLikeConsumer(taskName), "Excluded from runtime: $taskName")
        }
    }

    @Test
    fun `variant matching prevents cross-variant leakage between demoDebug, prodRelease, and JVM`() {
        assertTrue(TransformBridgeRules.producerVariantMatchesConsumerVariant("bundleLibCompileToJarDemoDebug", "demodebug"))
        assertFalse(TransformBridgeRules.producerVariantMatchesConsumerVariant("bundleLibCompileToJarProdRelease", "demodebug"))
        assertFalse(TransformBridgeRules.producerVariantMatchesConsumerVariant("bundleLibCompileToJarDemoDebug", "prodrelease"))
        assertTrue(TransformBridgeRules.producerVariantMatchesConsumerVariant("jar", ""))
        assertFalse(TransformBridgeRules.producerVariantMatchesConsumerVariant("createFullJarDemoDebug", ""))
        assertFalse(TransformBridgeRules.matchesConsumerTask("compileDemoDebugKotlin", "", ClasspathKind.COMPILE))
        assertTrue(TransformBridgeRules.matchesConsumerTask("installDist", "", ClasspathKind.RUNTIME))
    }

    @Test
    fun `embedded extractor init script preserves bridge rule predicates`() {
        val scriptText = String(GradleDaemonClient.loadInitScriptBytes(), Charsets.UTF_8)
        for (marker in listOf(
            "gwireExtractConfigVariant",
            "gwireProducerAllowsClasspathKind",
            "gwireProducerVariantMatchesConsumerVariant",
            "gwireIsCompileLikeConsumer",
            "gwireIsRuntimeLikeConsumer",
            "createfulljar",
            "bundlelibruntimetojar",
            "bundlelibcompiletojar",
            "artprofile"
        )) {
            assertTrue(marker in scriptText, "Init script missing expected marker '$marker'")
        }
    }
}
