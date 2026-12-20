package dev.gwire.core

import dev.gwire.core.analysis.query.BlastGranularity
import dev.gwire.core.analysis.query.BlastRadiusAnalyzer
import dev.gwire.core.analysis.query.BlastTargetKind
import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.health.HealthAnalyzer
import dev.gwire.core.analysis.graph.HotspotAnalyzer
import dev.gwire.core.analysis.health.LayerObservationKind
import dev.gwire.core.analysis.graph.ModuleAnalyzer
import dev.gwire.core.analysis.graph.NodeExplainer
import dev.gwire.core.analysis.query.PathFinder
import dev.gwire.core.analysis.rules.PluginAttributor
import dev.gwire.core.analysis.rules.PluginOwner
import dev.gwire.core.analysis.rules.PluginTier
import dev.gwire.core.locator.SourceLocationStatus
import dev.gwire.core.locator.SourceLocator
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.ModuleDependencyEdge
import dev.gwire.core.model.TaskGraphSnapshot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class Stage2AnalysisTest {
    @TempDir
    lateinit var tempDir: Path

    private fun multiLayerSnapshot(): TaskGraphSnapshot {
        return TaskGraphSnapshot(
            rootProject = "nia-stage2",
            requestedTasks = listOf(":app:assembleDemoDebug"),
            modulePlugins = mapOf(
                ":app" to listOf(
                    "org.gradle.api.plugins.JavaPlugin_Decorated",
                    "com.android.build.gradle.AppPlugin",
                    "org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradleSubplugin",
                    "dagger.hilt.android.plugin.HiltGradlePlugin",
                    "NiaAndroidApplicationConventionPlugin"
                ),
                ":feature:foryou:impl" to listOf(
                    "com.google.devtools.ksp.gradle.KspGradleSubplugin",
                    "NiaAndroidFeatureImplConventionPlugin"
                ),
                ":feature:search:impl" to listOf("com.android.build.gradle.LibraryPlugin"),
                ":core:data" to listOf(
                    "org.jetbrains.kotlin.gradle.internal.Kapt3GradleSubplugin",
                    "NiaAndroidLibraryConventionPlugin"
                ),
                ":core:model" to listOf("org.jetbrains.kotlin.jvm")
            ),
            moduleEdges = listOf(
                ModuleDependencyEdge(":app", ":feature:foryou:impl", "implementation"),
                ModuleDependencyEdge(":app", ":feature:foryou:impl", "demoDebugRuntimeClasspath"),
                ModuleDependencyEdge(":app", ":feature:foryou:impl", "prodReleaseRuntimeClasspath"),
                ModuleDependencyEdge(":app", ":core:data", "implementation"),
                ModuleDependencyEdge(":feature:foryou:impl", ":feature:search:impl", "implementation"),
                ModuleDependencyEdge(":core:data", ":core:model", "api"),
                ModuleDependencyEdge(":core:data", ":feature:search:impl", "implementation")
            ),
            nodes = listOf(
                GraphNode(":app:assembleDemoDebug", ":app", "org.gradle.api.DefaultTask", 0, 2),
                GraphNode(":app:hiltJavaCompileDemoDebug", ":app", "dagger.hilt.android.plugin.HiltTask", 1, 1),
                GraphNode(":feature:foryou:impl:kspDemoDebugKotlin", ":feature:foryou:impl", "com.google.devtools.ksp.gradle.KspTaskJvm", 2, 2),
                GraphNode(":feature:search:impl:bundleLibCompileToJarDemoDebug", ":feature:search:impl", "com.android.build.gradle.tasks.BundleLibraryClassesJar", 2, 0),
                GraphNode(":core:data:kaptDemoDebugKotlin", ":core:data", "org.jetbrains.kotlin.gradle.internal.KaptWithoutKotlincTask", 1, 1),
                GraphNode(":core:model:jar", ":core:model", "org.gradle.api.tasks.bundling.Jar", 1, 0)
            ),
            edges = listOf(
                GraphEdge(":app:assembleDemoDebug", ":app:hiltJavaCompileDemoDebug", EdgeType.EXPLICIT_DEPENDS, EdgeProvenance.OBSERVED, null, false),
                GraphEdge(":app:assembleDemoDebug", ":core:data:kaptDemoDebugKotlin", EdgeType.EXPLICIT_DEPENDS, EdgeProvenance.DECLARED, "implementation", true),
                GraphEdge(":app:hiltJavaCompileDemoDebug", ":feature:foryou:impl:kspDemoDebugKotlin", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, null, true),
                GraphEdge(":app:hiltJavaCompileDemoDebug", ":core:model:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, null, true),
                GraphEdge(":feature:foryou:impl:kspDemoDebugKotlin", ":feature:search:impl:bundleLibCompileToJarDemoDebug", EdgeType.TRANSFORM_BRIDGE, EdgeProvenance.INFERRED, "demoDebugCompileClasspath", true),
                GraphEdge(":core:data:kaptDemoDebugKotlin", ":core:model:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, null, true),
                GraphEdge(":core:data:kaptDemoDebugKotlin", ":feature:search:impl:bundleLibCompileToJarDemoDebug", EdgeType.TRANSFORM_BRIDGE, EdgeProvenance.INFERRED, "demoDebugCompileClasspath", true)
            )
        )
    }

    @Test
    fun `graph index matches direct snapshot analyzers and projects path modules with partitioned configs`() {
        val snap = multiLayerSnapshot()
        val index = GraphIndex.from(snap)

        assertEquals(ModuleAnalyzer.analyze(snap), ModuleAnalyzer.analyze(index))
        assertEquals(HotspotAnalyzer.analyze(snap, 5), HotspotAnalyzer.analyze(index, 5))
        assertEquals(NodeExplainer.explain(snap, ":app:assembleDemoDebug"), NodeExplainer.explain(index, ":app:assembleDemoDebug"))

        val pathResult = PathFinder.findPathBetween(index, ":app", ":feature:search:impl")
        assertTrue(pathResult.paths.isNotEmpty())
        assertTrue(pathResult.modulePaths.isNotEmpty())
        val firstModulePath = pathResult.modulePaths.first()
        assertEquals(":app", firstModulePath.modules.first())
        assertEquals(":feature:search:impl", firstModulePath.modules.last())

        val nullCfgStep = PathFinder.findPaths(index, ":feature:foryou:impl:kspDemoDebugKotlin").paths.first()
            .first { it.edge.toModuleOrSelf() == ":feature:foryou:impl" }
        assertTrue("implementation" in nullCfgStep.primaryConfigs)
        assertTrue("prodReleaseRuntimeClasspath" in nullCfgStep.secondaryConfigs)
        assertFalse("prodReleaseRuntimeClasspath" in nullCfgStep.primaryConfigs)
    }

    @Test
    fun `blast radius builds module-level graph and per-module task counts`() {
        val index = GraphIndex.from(multiLayerSnapshot())
        val result = BlastRadiusAnalyzer.analyze(index, ":core:model", granularity = BlastGranularity.MODULE)

        assertTrue(result.targetExists)
        assertEquals(BlastTargetKind.MODULE, result.targetKind)
        assertEquals(BlastGranularity.MODULE, result.granularity)
        assertEquals(listOf(":core:model"), result.seedModules)
        assertEquals(listOf(":app", ":core:data"), result.impactedModules)

        val coreDataNode = result.moduleGraph.nodes.first { it.module == ":core:data" }
        assertFalse(coreDataNode.isSeed)
        assertEquals(1, coreDataNode.impactedTaskCount)
        assertEquals(1, coreDataNode.observedTaskCount)
        assertEquals(0, coreDataNode.inferredTaskCount)

        assertTrue(result.moduleGraph.edges.any { it.fromModule == ":app" && it.toModule == ":core:data" })
    }

    @Test
    fun `plugin attributor tiers primary plugins separately from gradle builtin plugins`() {
        val composeAttr = PluginAttributor.attribute(
            "org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerTask",
            listOf("org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradleSubplugin")
        )
        assertEquals(PluginOwner.COMPOSE, composeAttr.owner)
        assertEquals(PluginTier.PRIMARY, composeAttr.tier)

        val tiered = PluginAttributor.classifyModulePlugins(
            listOf(
                "org.gradle.api.plugins.JavaPlugin_Decorated",
                "com.android.build.gradle.AppPlugin",
                "NiaAndroidApplicationConventionPlugin"
            )
        )
        assertEquals(1, tiered.gradleBuiltin.size)
        assertEquals(2, tiered.primary.size)
        assertEquals(listOf("NiaAndroidApplicationConventionPlugin"), PluginAttributor.conventionPlugins(listOf("org.gradle.api.plugins.JavaPlugin_Decorated", "NiaAndroidApplicationConventionPlugin")))
    }

    @Test
    fun `source locator finds direct literals and type-safe accessors or falls back honestly`() {
        Files.createDirectories(tempDir.resolve("app"))
        Files.writeString(
            tempDir.resolve("app/build.gradle.kts"),
            """
            plugins { id("nia.android.application") }
            dependencies {
                // implementation(project(":core:ignored"))
                implementation(projects.core.datastoreProto)
                implementation(project(":core:model"))
            }
            """.trimIndent()
        )

        val typeSafe = SourceLocator.locate(tempDir, ":app", ":core:datastore-proto")
        assertEquals(SourceLocationStatus.FOUND_DIRECT, typeSafe.status)
        assertEquals("app/build.gradle.kts", typeSafe.buildFilePath)
        assertEquals(4, typeSafe.lineNumber)
        assertTrue(typeSafe.snippet!!.contains("projects.core.datastoreProto"))

        val direct = SourceLocator.locate(tempDir, ":app", ":core:model")
        assertEquals(SourceLocationStatus.FOUND_DIRECT, direct.status)
        assertEquals(5, direct.lineNumber)

        val convention = SourceLocator.locate(
            tempDir,
            ":app",
            ":core:testing",
            fromModulePlugins = listOf("NiaAndroidApplicationConventionPlugin")
        )
        assertEquals(SourceLocationStatus.DECLARED_VIA_CONVENTION_OR_EXTERNAL, convention.status)
        assertNull(convention.lineNumber)
        assertNull(convention.snippet)
        assertEquals(listOf("NiaAndroidApplicationConventionPlugin"), convention.conventionPlugins)

        val missing = SourceLocator.locate(tempDir, ":missing:mod", ":core:model")
        assertEquals(SourceLocationStatus.BUILD_FILE_NOT_FOUND, missing.status)
    }

    @Test
    fun `health analyzer computes all five factual diagnostic categories`() {
        val defaultReport = HealthAnalyzer.analyze(multiLayerSnapshot())
        assertTrue(defaultReport.layerObservations.isEmpty())

        val report = HealthAnalyzer.analyze(multiLayerSnapshot(), includeLayerObservations = true)

        assertEquals(1, report.apiExposures.size)
        val exposure = report.apiExposures.single()
        assertEquals(":core:data", exposure.fromModule)
        assertEquals(":core:model", exposure.toModule)

        assertTrue(report.blastRadiusFootprint.isNotEmpty())
        val modelFootprint = report.blastRadiusFootprint.first { it.module == ":core:model" }
        assertEquals(2, modelFootprint.impactedModuleCount)
        assertEquals(40.0, modelFootprint.impactedModulePercent)

        assertTrue(report.pluginFootprint.any { it.pluginClass.startsWith("com.google.devtools.ksp.") && it.modules == listOf(":feature:foryou:impl") })
        assertTrue(report.pluginFootprint.any { it.pluginClass.startsWith("org.jetbrains.kotlin.compose.") && it.modules == listOf(":app") })
        assertEquals(1, report.explicitDependsSummary.totalCount)
        assertEquals(":app:assembleDemoDebug", report.explicitDependsSummary.entries.single().step.edge.from)

        assertTrue(report.layerObservations.any { it.kind == LayerObservationKind.CORE_TO_FEATURE && it.fromModule == ":core:data" })
        assertTrue(report.layerObservations.any { it.kind == LayerObservationKind.FEATURE_IMPL_TO_FEATURE_IMPL && it.fromModule == ":feature:foryou:impl" })
    }

    private fun GraphEdge.toModuleOrSelf(): String = GraphIndex.extractModulePath(to)
}
