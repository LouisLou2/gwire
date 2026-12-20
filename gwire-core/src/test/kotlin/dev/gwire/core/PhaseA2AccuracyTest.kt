package dev.gwire.core

import dev.gwire.core.analysis.rules.DependencyScopeClassifier
import dev.gwire.core.analysis.diff.DiffWarningKind
import dev.gwire.core.analysis.diff.GraphDiffer
import dev.gwire.core.analysis.health.HealthAnalyzer
import dev.gwire.core.analysis.graph.HotspotAnalyzer
import dev.gwire.core.analysis.graph.ModuleAnalyzer
import dev.gwire.core.analysis.graph.NodeExplainer
import dev.gwire.core.analysis.rules.PluginAttributor
import dev.gwire.core.analysis.health.WiringOrigin
import dev.gwire.core.cache.GitMetadataReader
import dev.gwire.core.locator.SourceLocationStatus
import dev.gwire.core.locator.SourceLocator
import dev.gwire.core.model.CollectorMetadata
import dev.gwire.core.model.DependencyScope
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.ModuleDependencyEdge
import dev.gwire.core.model.SnapshotCodec
import dev.gwire.core.model.TaskGraphSnapshot
import dev.gwire.core.model.TaskRole
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class PhaseA2AccuracyTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `dependency scope classifier parses AGP variants cleanly without substring leaks`() {
        assertEquals(DependencyScope.MAIN, DependencyScopeClassifier.classify("implementation"))
        assertEquals(DependencyScope.MAIN, DependencyScopeClassifier.classify("api"))
        assertEquals(DependencyScope.MAIN, DependencyScopeClassifier.classify("demoDebugCompileClasspath"))
        assertEquals(DependencyScope.MAIN, DependencyScopeClassifier.classify("demoBenchmarkReleaseTestedApks"))
        assertEquals(DependencyScope.MAIN, DependencyScopeClassifier.classify("kspDemoDebug"))

        assertEquals(DependencyScope.TEST, DependencyScopeClassifier.classify("testImplementation"))
        assertEquals(DependencyScope.TEST, DependencyScopeClassifier.classify("testDemoImplementation"))
        assertEquals(DependencyScope.TEST, DependencyScopeClassifier.classify("demoDebugUnitTestCompileClasspath"))
        assertEquals(DependencyScope.TEST, DependencyScopeClassifier.classify("testFixturesImplementation"))

        assertEquals(DependencyScope.ANDROID_TEST, DependencyScopeClassifier.classify("androidTestImplementation"))
        assertEquals(DependencyScope.ANDROID_TEST, DependencyScopeClassifier.classify("demoDebugAndroidTestCompileClasspath"))

        assertEquals(DependencyScope.LINT, DependencyScopeClassifier.classify("demoDebugLintChecksClasspath"))
        assertEquals(DependencyScope.LINT, DependencyScopeClassifier.classify("demoDebugUnitTestLintChecksClasspath"))
        assertEquals(DependencyScope.LINT, DependencyScopeClassifier.classify("lintPublish"))

        assertEquals(DependencyScope.UNKNOWN, DependencyScopeClassifier.classify("customProprietaryBucket"))
    }

    @Test
    fun `scope filtering excludes test-only edges with disclosure and preserves test root inclusion`() {
        val snapshot = TaskGraphSnapshot(
            rootProject = "scope-test",
            requestedTasks = listOf(":app:assembleDemoDebug"),
            moduleEdges = listOf(
                ModuleDependencyEdge(":app", ":feature:interests:impl", "implementation"),
                ModuleDependencyEdge(":feature:interests:impl", ":feature:topic:impl", "testImplementation"),
                ModuleDependencyEdge(":feature:interests:impl", ":feature:topic:impl", "demoDebugUnitTestCompileClasspath"),
                ModuleDependencyEdge(":feature:interests:impl", ":feature:topic:impl", "customMystery")
            ),
            nodes = listOf(
                GraphNode(":app:assembleDemoDebug", ":app", "org.gradle.api.DefaultTask", 0, 1, TaskRole.LIFECYCLE_ANCHOR),
                GraphNode(":feature:interests:impl:compileDemoDebugKotlin", ":feature:interests:impl", "org.jetbrains.kotlin.gradle.tasks.KotlinCompile", 1, 0, TaskRole.WORK),
                GraphNode(":feature:topic:impl:compileDemoDebugKotlin", ":feature:topic:impl", "org.jetbrains.kotlin.gradle.tasks.KotlinCompile", 0, 0, TaskRole.WORK)
            ),
            edges = listOf(
                GraphEdge(":app:assembleDemoDebug", ":feature:interests:impl:compileDemoDebugKotlin", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, null, true)
            )
        )

        val defaultModules = ModuleAnalyzer.analyze(snapshot)
        assertTrue(defaultModules.couplings.none { it.fromModule == ":feature:interests:impl" && it.toModule == ":feature:topic:impl" })
        assertEquals(1, defaultModules.hiddenNonMainModulePairs)
        assertEquals(2, defaultModules.hiddenScopeCounts[DependencyScope.TEST])
        assertEquals(1, defaultModules.hiddenScopeCounts[DependencyScope.UNKNOWN])

        val optInAll = ModuleAnalyzer.analyze(snapshot, includeAllScopes = true)
        assertTrue(optInAll.couplings.any { it.fromModule == ":feature:interests:impl" && it.toModule == ":feature:topic:impl" })
        assertEquals(0, optInAll.hiddenNonMainModulePairs)

        val testRootSnap = snapshot.copy(requestedTasks = listOf(":feature:interests:impl:testDemoDebugUnitTest"))
        val testRootModules = ModuleAnalyzer.analyze(testRootSnap)
        assertTrue(testRootModules.couplings.any { it.fromModule == ":feature:interests:impl" && it.toModule == ":feature:topic:impl" })
    }

    @Test
    fun `explicit depends wiring origin classifies tool wired vs third party vs project authored`() {
        assertEquals(
            WiringOrigin.TOOL_WIRED,
            HealthAnalyzer.classifyWiringOrigin(
                "com.android.build.gradle.internal.res.LinkApplicationAndroidResourcesTask",
                "com.android.build.gradle.tasks.MapSourceSetPathsTask"
            )
        )
        assertEquals(
            WiringOrigin.THIRD_PARTY,
            HealthAnalyzer.classifyWiringOrigin(
                "com.android.build.gradle.tasks.PackageApplication",
                "com.google.gms.googleservices.GoogleServicesTask"
            )
        )
        assertEquals(
            WiringOrigin.THIRD_PARTY,
            HealthAnalyzer.classifyWiringOrigin(
                "io.gitlab.arturbosch.detekt.Detekt",
                "org.gradle.api.tasks.Copy"
            )
        )
        assertEquals(
            WiringOrigin.THIRD_PARTY,
            HealthAnalyzer.classifyWiringOrigin(
                "org.jlleitschuh.gradle.ktlint.tasks.KtLintCheckTask",
                "org.gradle.api.tasks.Copy"
            )
        )
        assertEquals(
            WiringOrigin.THIRD_PARTY,
            HealthAnalyzer.classifyWiringOrigin(
                "com.apollographql.apollo.gradle.internal.ApolloGenerateSourcesTask",
                "org.gradle.api.tasks.Copy"
            )
        )
        assertEquals(
            WiringOrigin.PROJECT_AUTHORED,
            HealthAnalyzer.classifyWiringOrigin(
                "org.gradle.api.DefaultTask",
                "org.jetbrains.kotlin.gradle.tasks.KotlinCompile"
            )
        )
    }

    @Test
    fun `exact ksp plugin matching ignores HelpTasksPlugin and scopes dynamically to active modules`() {
        val helpAndReport = listOf(
            "org.gradle.api.plugins.HelpTasksPlugin_Decorated",
            "org.gradle.api.plugins.SoftwareReportingTasksPlugin_Decorated"
        )

        val snapshot = TaskGraphSnapshot(
            rootProject = "plugins-test",
            requestedTasks = listOf(":app:assembleDemoDebug"),
            modulePlugins = mapOf(
                ":app" to (helpAndReport + listOf("org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradleSubplugin")),
                ":core:model" to helpAndReport,
                ":unused-benchmark" to listOf("com.google.devtools.ksp.gradle.KspGradleSubplugin")
            ),
            nodes = listOf(
                GraphNode(":app:compileDemoDebugKotlin", ":app", "org.jetbrains.kotlin.gradle.tasks.KotlinCompile", 0, 1, TaskRole.WORK),
                GraphNode(":core:model:jar", ":core:model", "org.gradle.api.tasks.bundling.Jar", 1, 0, TaskRole.WORK)
            ),
            edges = listOf(
                GraphEdge(":app:compileDemoDebugKotlin", ":core:model:jar", EdgeType.TRANSFORM_BRIDGE, EdgeProvenance.INFERRED, "demoDebugCompileClasspath", true)
            )
        )

        val health = HealthAnalyzer.analyze(snapshot)
        assertEquals(2, health.totalModules)
        assertEquals(3, health.totalEvaluatedProjects)
        assertTrue(health.pluginFootprint.none { it.displayName == "HelpTasksPlugin" || it.displayName == "SoftwareReportingTasksPlugin" })
        val composeFootprint = health.pluginFootprint.first { it.displayName == "ComposeCompilerGradleSubplugin" }
        assertTrue(composeFootprint.isCompilerPlugin)
        assertEquals(1, composeFootprint.moduleCount)
        assertTrue(health.pluginFootprint.none { it.displayName == "KspGradleSubplugin" })
    }

    @Test
    fun `lifecycle anchor exclusion, exported surface, entry roots, and module cycles work accurately`() {
        val snapshot = TaskGraphSnapshot(
            rootProject = "cycles-hubs",
            requestedTasks = listOf(":a:run"),
            moduleEdges = listOf(
                ModuleDependencyEdge(":a", ":b", "implementation"),
                ModuleDependencyEdge(":b", ":a", "implementation")
            ),
            nodes = listOf(
                GraphNode(":a:run", ":a", "org.gradle.api.DefaultTask", 0, 1, TaskRole.WORK),
                GraphNode(":a:preBuild", ":a", "org.gradle.api.DefaultTask", 3, 0, TaskRole.LIFECYCLE_ANCHOR),
                GraphNode(":a:workA", ":a", "org.jetbrains.kotlin.gradle.tasks.KotlinCompile", 2, 0, TaskRole.WORK),
                GraphNode(":b:workB", ":b", "org.jetbrains.kotlin.gradle.tasks.KotlinCompile", 1, 1, TaskRole.WORK)
            ),
            edges = listOf(
                GraphEdge(":a:run", ":b:workB", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, null, true),
                GraphEdge(":b:workB", ":a:workA", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, null, true),
                GraphEdge(":a:workA", ":a:preBuild", EdgeType.EXPLICIT_DEPENDS, EdgeProvenance.OBSERVED, null, false),
                GraphEdge(":b:workB", ":a:preBuild", EdgeType.EXPLICIT_DEPENDS, EdgeProvenance.OBSERVED, null, true),
                GraphEdge(":a:run", ":a:preBuild", EdgeType.EXPLICIT_DEPENDS, EdgeProvenance.OBSERVED, null, false),
                GraphEdge(":a:run", ":a:workA", EdgeType.EXPLICIT_DEPENDS, EdgeProvenance.OBSERVED, null, false)
            )
        )

        val hotspotsDefault = HotspotAnalyzer.analyze(snapshot, top = 10)
        assertFalse(hotspotsDefault.couplingHubs.any { it.taskPath == ":a:preBuild" })
        assertEquals(1, hotspotsDefault.hiddenLifecycleAnchorHubs)
        assertEquals(":a:preBuild", hotspotsDefault.lifecycleAnchorHubs.single().taskPath)

        val hotspotsWithAnchors = HotspotAnalyzer.analyze(snapshot, top = 10, includeLifecycleAnchors = true)
        assertEquals(":a:preBuild", hotspotsWithAnchors.couplingHubs.first().taskPath)

        val modules = ModuleAnalyzer.analyze(snapshot)
        assertEquals(listOf(listOf(":a", ":b")), modules.moduleCycles)
        val modA = modules.modules.first { it.module == ":a" }
        assertTrue(":a:run" in modA.entryRoots)
        assertTrue(":a:workA" in modA.exportedSurface)

        val explainA = NodeExplainer.explain(snapshot, ":a:run")
        assertTrue(":a:run" in explainA.moduleEntryRoots)
        assertTrue(":a:workA" in explainA.moduleExportedSurface)
    }

    @Test
    fun `source locator scans included build-logic convention plugins with multi-match support`() {
        Files.writeString(tempDir.resolve("settings.gradle.kts"), "includeBuild(\"build-logic\")\n")
        Files.createDirectories(tempDir.resolve("feature/topic/impl"))
        Files.writeString(
            tempDir.resolve("feature/topic/impl/build.gradle.kts"),
            "plugins { id(\"nowinandroid.android.feature\") }\n"
        )
        Files.createDirectories(tempDir.resolve("build-logic/convention/src/main/kotlin"))
        Files.writeString(
            tempDir.resolve("build-logic/convention/src/main/kotlin/AndroidFeatureImplConventionPlugin.kt"),
            """
            class AndroidFeatureImplConventionPlugin : Plugin<Project> {
                override fun apply(target: Project) {
                    target.dependencies {
                        add("implementation", project(":core:ui"))
                        add("implementation", project(":core:designsystem"))
                        add("testImplementation", project(":core:ui"))
                    }
                }
            }
            """.trimIndent()
        )

        val res = SourceLocator.locate(
            projectDir = tempDir,
            fromModule = ":feature:topic:impl",
            toModule = ":core:ui",
            fromModulePlugins = listOf("AndroidFeatureImplConventionPlugin")
        )
        assertEquals(SourceLocationStatus.FOUND_IN_CONVENTION_PLUGIN, res.status)
        assertEquals(2, res.matches.size)
        assertEquals(4, res.lineNumber)
        assertEquals("build-logic/convention/src/main/kotlin/AndroidFeatureImplConventionPlugin.kt", res.buildFilePath)
    }

    @Test
    fun `codec ignores unknown keys, git reader handles refs and detached head, differ warns on task mismatch`() {
        val rawJson = """
        {
          "schemaVersion": 1,
          "futureUnknownField": "ignored",
          "rootProject": "sample",
          "requestedTasks": [":app:assemble"],
          "nodes": [{"path": ":app:assemble", "module": ":app", "taskType": "org.gradle.api.DefaultTask", "inDegree": 0, "outDegree": 0, "unknownNodeKey": 123}],
          "edges": []
        }
        """.trimIndent()
        val decoded = SnapshotCodec.decode(rawJson)
        assertEquals("sample", decoded.rootProject)

        val gitDir = tempDir.resolve("repo/.git/refs/heads/feat")
        Files.createDirectories(gitDir)
        Files.writeString(tempDir.resolve("repo/.git/HEAD"), "ref: refs/heads/feat/phase-a2\n")
        Files.writeString(gitDir.resolve("phase-a2"), "abcdef1234567890abcdef1234567890abcdef12\n")
        val gitInfo = GitMetadataReader.read(tempDir.resolve("repo"))
        assertEquals("feat/phase-a2", gitInfo.branch)
        assertEquals("abcdef1", gitInfo.shortSha)
        assertNull(GitMetadataReader.read(tempDir.resolve("missing")).branch)

        val base = decoded.copy(collector = CollectorMetadata("9.9.2", "2.0.0", emptyList()))
        val other = decoded.copy(
            collector = CollectorMetadata("9.9.2", "2.0.0", emptyList()),
            requestedTasks = listOf(":app:bundle")
        )
        val diff = GraphDiffer.diff(base, other)
        assertTrue(diff.structuredWarnings.any { it.kind == DiffWarningKind.REQUESTED_TASKS_MISMATCH })
    }
}
