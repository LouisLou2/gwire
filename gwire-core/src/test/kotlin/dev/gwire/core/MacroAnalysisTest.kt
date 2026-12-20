package dev.gwire.core

import dev.gwire.core.analysis.query.BlastRadiusAnalyzer
import dev.gwire.core.analysis.query.BlastTargetKind
import dev.gwire.core.analysis.graph.CouplingKind
import dev.gwire.core.analysis.graph.HotspotAnalyzer
import dev.gwire.core.analysis.graph.ModuleAnalyzer
import dev.gwire.core.analysis.graph.NodeExplainer
import dev.gwire.core.analysis.rules.PluginAttributor
import dev.gwire.core.analysis.rules.PluginOwner
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.ModuleDependencyEdge
import dev.gwire.core.model.SnapshotCodec
import dev.gwire.core.model.TaskGraphSnapshot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MacroAnalysisTest {
    private fun loadFixture(name: String): TaskGraphSnapshot {
        val stream = requireNotNull(javaClass.getResourceAsStream("/fixtures/$name")) {
            "Missing fixture: $name"
        }
        return SnapshotCodec.decode(stream.bufferedReader().readText())
    }

    @Test
    fun `module analyzer summarizes modules and detects coupled fixture edge under 50ms`() {
        val baseline = loadFixture("nia-demo-debug.json")
        val coupled = loadFixture("nia-demo-debug-coupled.json")

        // Warm up once outside timed assertion, then verify pure in-memory latency < 50ms.
        ModuleAnalyzer.analyze(baseline)
        val startNanos = System.nanoTime()
        val baseReport = ModuleAnalyzer.analyze(baseline)
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000
        val coupledReport = ModuleAnalyzer.analyze(coupled)

        assertTrue(elapsedMs < 50, "ModuleAnalyzer took ${elapsedMs}ms on nia-demo-debug")
        assertTrue(baseReport.totalModules > 10)
        assertEquals(baseline.nodes.size, baseReport.totalTasks)
        assertFalse(
            baseReport.couplings.any { it.fromModule == ":feature:foryou:impl" && it.toModule == ":feature:search:impl" }
        )
        assertTrue(
            coupledReport.couplings.any { it.fromModule == ":feature:foryou:impl" && it.toModule == ":feature:search:impl" }
        )
    }

    @Test
    fun `module analyzer excludes ORDERING_ONLY and FINALIZER edges`() {
        val snap = TaskGraphSnapshot(
            rootProject = "synthetic",
            requestedTasks = listOf(":app:build"),
            nodes = listOf(
                GraphNode(":app:build", ":app", "DefaultTask", 0, 0),
                GraphNode(":lib:cleanup", ":lib", "Delete", 0, 0),
                GraphNode(":lib:check", ":lib", "DefaultTask", 0, 0)
            ),
            edges = listOf(
                GraphEdge(":app:build", ":lib:cleanup", EdgeType.FINALIZER, EdgeProvenance.OBSERVED, null, true),
                GraphEdge(":app:build", ":lib:check", EdgeType.ORDERING_ONLY, EdgeProvenance.OBSERVED, null, true)
            )
        )

        val report = ModuleAnalyzer.analyze(snap)
        assertTrue(report.couplings.isEmpty())
        assertTrue(report.modules.all { it.fanInModules == 0 && it.fanOutModules == 0 })
    }

    @Test
    fun `hotspot analyzer identifies hubs, transform bridges, and longest chain under 50ms`() {
        val debugSnap = loadFixture("nia-demo-debug.json")
        val releaseSnap = loadFixture("nia-prod-release.json")

        HotspotAnalyzer.analyze(debugSnap, top = 5)
        val startNanos = System.nanoTime()
        val debugHotspots = HotspotAnalyzer.analyze(debugSnap, top = 5)
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000
        val releaseHotspots = HotspotAnalyzer.analyze(releaseSnap, top = 5)

        assertTrue(elapsedMs < 50, "HotspotAnalyzer took ${elapsedMs}ms on nia-demo-debug")
        assertEquals(5, debugHotspots.couplingHubs.size)
        assertTrue(debugHotspots.couplingHubs.zipWithNext().all { (a, b) -> a.fanIn >= b.fanIn })
        assertTrue(debugHotspots.transformBridgeProducers.isNotEmpty())
        assertTrue(debugHotspots.longestChain.hopCount >= 3)
        assertEquals(debugHotspots.longestChain.hopCount + 1, debugHotspots.longestChain.tasks.size)
        assertTrue(releaseHotspots.couplingHubs.isNotEmpty())
    }

    @Test
    fun `hotspot analyzer excludes ordering finalizer and survives synthetic cycles`() {
        val snap = TaskGraphSnapshot(
            rootProject = "synthetic",
            requestedTasks = listOf(":root"),
            nodes = listOf(
                GraphNode(":root", ":", "DefaultTask", 0, 1),
                GraphNode(":mid1", ":", "DefaultTask", 1, 1),
                GraphNode(":mid2", ":", "DefaultTask", 1, 1),
                GraphNode(":leaf", ":", "DefaultTask", 1, 0),
                GraphNode(":cycA", ":", "DefaultTask", 1, 1),
                GraphNode(":cycB", ":", "DefaultTask", 1, 1)
            ),
            edges = listOf(
                GraphEdge(":root", ":mid1", EdgeType.EXPLICIT_DEPENDS, EdgeProvenance.OBSERVED, null, false),
                GraphEdge(":mid1", ":mid2", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, null, false),
                GraphEdge(":mid2", ":leaf", EdgeType.TRANSFORM_BRIDGE, EdgeProvenance.INFERRED, "compileClasspath", false),
                GraphEdge(":root", ":leaf", EdgeType.ORDERING_ONLY, EdgeProvenance.OBSERVED, null, false),
                GraphEdge(":root", ":leaf", EdgeType.FINALIZER, EdgeProvenance.OBSERVED, null, false),
                GraphEdge(":cycA", ":cycB", EdgeType.EXPLICIT_DEPENDS, EdgeProvenance.OBSERVED, null, false),
                GraphEdge(":cycB", ":cycA", EdgeType.EXPLICIT_DEPENDS, EdgeProvenance.OBSERVED, null, false)
            )
        )

        val report = HotspotAnalyzer.analyze(snap, top = 10)
        assertEquals(3, report.longestChain.hopCount)
        assertEquals(listOf(":root", ":mid1", ":mid2", ":leaf"), report.longestChain.tasks)
        assertEquals(1, report.couplingHubs.first { it.taskPath == ":leaf" }.fanIn)
    }

    @Test
    fun `blast radius analyzer computes task and module impact under 50ms`() {
        val snapshot = loadFixture("nia-demo-debug.json")

        BlastRadiusAnalyzer.analyze(snapshot, ":core:model:jar")
        val startNanos = System.nanoTime()
        val taskImpact = BlastRadiusAnalyzer.analyze(snapshot, ":core:model:jar")
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000
        val moduleImpact = BlastRadiusAnalyzer.analyze(snapshot, ":core:model")

        assertTrue(elapsedMs < 50, "BlastRadiusAnalyzer took ${elapsedMs}ms on nia-demo-debug")
        assertTrue(taskImpact.targetExists)
        assertEquals(BlastTargetKind.TASK, taskImpact.targetKind)
        assertTrue(":app:assembleDemoDebug" in taskImpact.affectedRootTasks)
        assertTrue(taskImpact.impactedModules.contains(":app"))
        assertTrue(taskImpact.totalImpactedTasks > 10)
        assertTrue((taskImpact.observedImpactedTasks.toSet() intersect taskImpact.inferredImpactedTasks.toSet()).isEmpty())

        assertTrue(moduleImpact.targetExists)
        assertEquals(BlastTargetKind.MODULE, moduleImpact.targetKind)
        assertTrue(moduleImpact.seedTasks.contains(":core:model:jar"))
        assertTrue(moduleImpact.affectedRootTasks.contains(":app:assembleDemoDebug"))
    }

    @Test
    fun `blast radius prioritizes OBSERVED over INFERRED and suggests unknown targets`() {
        val snap = TaskGraphSnapshot(
            rootProject = "synthetic",
            requestedTasks = listOf(":app:assemble"),
            moduleEdges = listOf(ModuleDependencyEdge(":app", ":core", "implementation")),
            nodes = listOf(
                GraphNode(":app:assemble", ":app", "DefaultTask", 0, 2),
                GraphNode(":app:compile", ":app", "KotlinCompile", 1, 1),
                GraphNode(":app:packageOnly", ":app", "DefaultTask", 1, 1),
                GraphNode(":core:jar", ":core", "Jar", 2, 0)
            ),
            edges = listOf(
                GraphEdge(":app:assemble", ":app:compile", EdgeType.EXPLICIT_DEPENDS, EdgeProvenance.OBSERVED, null, false),
                GraphEdge(":app:assemble", ":app:packageOnly", EdgeType.EXPLICIT_DEPENDS, EdgeProvenance.OBSERVED, null, false),
                GraphEdge(":app:compile", ":core:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, null, true),
                GraphEdge(":app:compile", ":core:jar", EdgeType.TRANSFORM_BRIDGE, EdgeProvenance.INFERRED, "compileClasspath", true),
                GraphEdge(":app:packageOnly", ":core:jar", EdgeType.TRANSFORM_BRIDGE, EdgeProvenance.INFERRED, "runtimeClasspath", true)
            )
        )

        val result = BlastRadiusAnalyzer.analyze(snap, ":core:jar")
        assertEquals(listOf(":app:assemble", ":app:compile"), result.observedImpactedTasks)
        assertEquals(listOf(":app:packageOnly"), result.inferredImpactedTasks)

        val unknown = BlastRadiusAnalyzer.analyze(snap, ":core:missing")
        assertFalse(unknown.targetExists)
        assertEquals(BlastTargetKind.UNKNOWN, unknown.targetKind)
        assertTrue(unknown.suggestions.isNotEmpty())
    }

    @Test
    fun `plugin attributor maps AGP, KGP, Gradle Core, Convention, Third-Party, and Custom owners`() {
        val agp = PluginAttributor.attribute(
            "com.android.build.gradle.internal.tasks.CheckAarMetadataTask",
            listOf("com.android.build.gradle.AppPlugin")
        )
        assertEquals(PluginOwner.AGP, agp.owner)

        val kgp = PluginAttributor.attribute(
            "org.jetbrains.kotlin.gradle.tasks.KotlinCompile",
            listOf("org.jetbrains.kotlin.gradle.plugin.KotlinPluginWrapper")
        )
        assertEquals(PluginOwner.KGP, kgp.owner)

        val gradleCore = PluginAttributor.attribute(
            "org.gradle.api.tasks.bundling.Jar",
            listOf("org.gradle.api.plugins.JavaPlugin_Decorated")
        )
        assertEquals(PluginOwner.GRADLE_CORE, gradleCore.owner)

        val conventionByPkg = PluginAttributor.attribute(
            "dev.gwire.convention.VerifyLicensesTask",
            listOf("dev.gwire.convention.AppConventionPlugin")
        )
        assertEquals(PluginOwner.CONVENTION, conventionByPkg.owner)

        val conventionDefault = PluginAttributor.attribute(
            "org.gradle.api.DefaultTask",
            listOf("Gwire_kotlin_jvmPlugin")
        )
        assertEquals(PluginOwner.CONVENTION, conventionDefault.owner)

        val thirdParty = PluginAttributor.attribute(
            "com.diffplug.gradle.spotless.SpotlessTask",
            listOf("com.diffplug.gradle.spotless.SpotlessPlugin")
        )
        assertEquals(PluginOwner.THIRD_PARTY, thirdParty.owner)

        val custom = PluginAttributor.attribute("com.example.CustomTask", emptyList())
        assertEquals(PluginOwner.CUSTOM, custom.owner)

        val snap = TaskGraphSnapshot(
            rootProject = "sample",
            requestedTasks = listOf(":lib:jar"),
            modulePlugins = mapOf(":lib" to listOf("org.gradle.api.plugins.JavaPlugin_Decorated")),
            nodes = listOf(GraphNode(":lib:jar", ":lib", "org.gradle.api.tasks.bundling.Jar", 0, 0)),
            edges = emptyList()
        )
        val explanation = NodeExplainer.explain(snap, ":lib:jar")
        assertNotNull(explanation.pluginAttribution)
        assertEquals(PluginOwner.GRADLE_CORE, explanation.pluginAttribution?.owner)
    }

    @Test
    fun `module analyzer resolves transitive hops, partitions configs, and exposes taskBridges`() {
        val snap = TaskGraphSnapshot(
            rootProject = "nia-sample",
            requestedTasks = listOf(":app:assembleDemoDebug"),
            moduleEdges = listOf(
                ModuleDependencyEdge(":app", ":core:data", "implementation"),
                ModuleDependencyEdge(":app", ":core:data", "demoDebugCompileClasspath"),
                ModuleDependencyEdge(":app", ":core:data", "prodReleaseCompileClasspath"),
                ModuleDependencyEdge(":app", ":core:data", "demoDebugUnitTestCompileClasspath"),
                ModuleDependencyEdge(":core:data", ":core:database", "api"),
                ModuleDependencyEdge(":core:data", ":core:database", "demoDebugRuntimeClasspath")
            ),
            nodes = listOf(
                GraphNode(":app:assembleDemoDebug", ":app", "DefaultTask", 0, 2),
                GraphNode(":app:checkDemoDebugAarMetadata", ":app", "CheckAarMetadataTask", 1, 1),
                GraphNode(":core:data:bundleLibCompileToJarDemoDebug", ":core:data", "BundleLibraryClassesJar", 1, 1),
                GraphNode(":core:database:writeDemoDebugAarMetadata", ":core:database", "WriteAarMetadataTask", 1, 0)
            ),
            edges = listOf(
                GraphEdge(
                    from = ":app:assembleDemoDebug",
                    to = ":core:data:bundleLibCompileToJarDemoDebug",
                    type = EdgeType.TRANSFORM_BRIDGE,
                    provenance = EdgeProvenance.INFERRED,
                    configName = "demoDebugCompileClasspath",
                    isCrossModule = true
                ),
                GraphEdge(
                    from = ":app:checkDemoDebugAarMetadata",
                    to = ":core:database:writeDemoDebugAarMetadata",
                    type = EdgeType.ARTIFACT_BRIDGE,
                    provenance = EdgeProvenance.OBSERVED,
                    configName = null,
                    isCrossModule = true
                )
            )
        )

        val report = ModuleAnalyzer.analyze(snap)
        assertEquals("demoDebug", report.activeVariant)
        assertEquals(1, report.hiddenScopeCounts[dev.gwire.core.model.DependencyScope.TEST])

        val directAppToData = report.couplings.first { it.fromModule == ":app" && it.toModule == ":core:data" }
        assertTrue(directAppToData.isDirect)
        assertEquals(CouplingKind.DIRECT, directAppToData.couplingKind)
        assertTrue(directAppToData.transitiveVia.isEmpty())
        assertEquals(listOf("implementation", "demoDebugCompileClasspath"), directAppToData.primaryConfigs)
        assertEquals(listOf("prodReleaseCompileClasspath"), directAppToData.secondaryConfigs)

        val reportAllScopes = ModuleAnalyzer.analyze(snap, includeAllScopes = true)
        val directAllScopes = reportAllScopes.couplings.first { it.fromModule == ":app" && it.toModule == ":core:data" }
        assertEquals(listOf("demoDebugUnitTestCompileClasspath", "prodReleaseCompileClasspath"), directAllScopes.secondaryConfigs)
        assertEquals(1, directAppToData.taskBridges.size)
        assertEquals(EdgeProvenance.INFERRED, directAppToData.taskBridges.single().provenance)

        val transitiveAppToDb = report.couplings.first { it.fromModule == ":app" && it.toModule == ":core:database" }
        assertFalse(transitiveAppToDb.isDirect)
        assertEquals(CouplingKind.TRANSITIVE, transitiveAppToDb.couplingKind)
        assertEquals(listOf(":core:data"), transitiveAppToDb.transitiveVia)
        assertEquals(1, transitiveAppToDb.taskBridges.size)
        assertEquals(":app:checkDemoDebugAarMetadata", transitiveAppToDb.taskBridges.single().from)
        assertEquals(":core:database:writeDemoDebugAarMetadata", transitiveAppToDb.taskBridges.single().to)
    }
}
