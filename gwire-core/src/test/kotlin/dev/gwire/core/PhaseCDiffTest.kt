package dev.gwire.core

import dev.gwire.core.analysis.diff.CiDiffReportGenerator
import dev.gwire.core.analysis.diff.CiDiffThresholds
import dev.gwire.core.analysis.diff.DiffWarningKind
import dev.gwire.core.analysis.diff.VariantDiffAnalyzer
import dev.gwire.core.model.CollectorMetadata
import dev.gwire.core.model.DependencyScope
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.ModuleDependencyEdge
import dev.gwire.core.model.TaskGraphSnapshot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PhaseCDiffTest {
    private fun makeSnapshot(
        requestedTask: String,
        shortSha: String = "abc1234",
        gradleVersion: String = "9.9.2",
        includeExtraFeature: Boolean = false
    ): TaskGraphSnapshot {
        val nodes = mutableListOf(
            GraphNode(":app:assemble", ":app", "org.gradle.api.DefaultTask", 0, 1),
            GraphNode(":core:model:jar", ":core:model", "org.gradle.api.tasks.bundling.Jar", 1, 0)
        )
        val edges = mutableListOf(
            GraphEdge(":app:assemble", ":core:model:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, "implementation", true)
        )
        val moduleEdges = mutableListOf(
            ModuleDependencyEdge(":app", ":core:model", "implementation", DependencyScope.MAIN)
        )
        if (includeExtraFeature) {
            nodes += GraphNode(":feature:debugkit:jar", ":feature:debugkit", "org.gradle.api.tasks.bundling.Jar", 1, 0)
            edges += GraphEdge(":app:assemble", ":feature:debugkit:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, "implementation", true)
            moduleEdges += ModuleDependencyEdge(":app", ":feature:debugkit", "implementation", DependencyScope.MAIN)
        }
        return TaskGraphSnapshot(
            schemaVersion = 1,
            generatedAt = "2026-12-05T01:00:00Z",
            collector = CollectorMetadata(
                gradleVersion = gradleVersion,
                extractorVersion = "2.0.0",
                flags = emptyList(),
                hooksFired = true,
                gitBranch = "main",
                gitShortSha = shortSha
            ),
            rootProject = "sample-app",
            requestedTasks = listOf(requestedTask),
            modulePlugins = mapOf(":app" to listOf("com.android.application")),
            moduleEdges = moduleEdges,
            nodes = nodes,
            edges = edges
        )
    }

    @Test
    fun `CI PR markdown report is byte-identical across calls and excludes timestamps or host paths`() {
        val base = makeSnapshot(":app:assembleDemoDebug", shortSha = "111aaaa", includeExtraFeature = false)
        val curr = makeSnapshot(":app:assembleDemoDebug", shortSha = "222bbbb", includeExtraFeature = true)

        val first = CiDiffReportGenerator.generate(base, curr, CiDiffThresholds(maxCascadingEntries = 1))
        val second = CiDiffReportGenerator.generate(base, curr, CiDiffThresholds(maxCascadingEntries = 1))

        assertEquals(first.markdown, second.markdown)
        assertTrue(first.hasSignificantChanges)
        // Normal module addition is NOT a hard architecture regression.
        assertFalse(first.hasRegression)
        assertFalse(first.hasApiExposureRegression)
        assertEquals(listOf(":feature:debugkit"), first.addedModules)
        assertEquals(1, first.totalCascadingEntryEdges)
        assertFalse(first.markdown.contains("2026-12-05T01:00:00Z"))
        assertFalse(first.markdown.contains("/home/"))
        val userName = System.getProperty("user.name").orEmpty()
        if (userName.isNotBlank() && !first.baselineLabel.contains(userName)) {
            assertFalse(first.markdown.contains(userName))
        }
        assertTrue(first.markdown.contains("Added Module Couplings (1)"))
        assertTrue(first.markdown.contains("Blast Radius Delta"))
    }

    @Test
    fun `CI thresholds suppress noisy no-op diffs while reporting below-threshold status`() {
        val base = makeSnapshot(":app:assembleDemoDebug", includeExtraFeature = false)
        val curr = makeSnapshot(":app:assembleDemoDebug", includeExtraFeature = true)

        val highThreshold = CiDiffReportGenerator.generate(
            base,
            curr,
            CiDiffThresholds(minModuleDelta = 5, minEdgeDelta = 5)
        )
        assertFalse(highThreshold.hasSignificantChanges)
        assertTrue(highThreshold.markdown.contains("below configured noise threshold"))
    }

    @Test
    fun `VariantDiffAnalyzer detects debug module leakage and preserves non-task warnings`() {
        val release = makeSnapshot(":app:assembleProdRelease", gradleVersion = "9.9.2", includeExtraFeature = false)
        val debug = makeSnapshot(":app:assembleDemoDebug", gradleVersion = "9.9.2", includeExtraFeature = true)

        val report = VariantDiffAnalyzer.compare(release, debug)
        assertFalse(report.isEmpty)
        assertEquals(listOf(":feature:debugkit"), report.targetOnlyModules)
        assertEquals(1, report.targetOnlyMainCouplings.size)
        assertEquals(":feature:debugkit", report.targetOnlyMainCouplings.single().toModule)
        assertTrue(report.warnings.none { it.kind == DiffWarningKind.REQUESTED_TASKS_MISMATCH })
        val md = VariantDiffAnalyzer.renderMarkdown(report)
        assertTrue(md.contains("## gwire Variant Comparison"))
        assertTrue(md.contains(":feature:debugkit"))

        val versionMismatchDebug = makeSnapshot(":app:assembleDemoDebug", gradleVersion = "8.14.3", includeExtraFeature = true)
        val withWarning = VariantDiffAnalyzer.compare(release, versionMismatchDebug)
        assertTrue(withWarning.warnings.any { it.kind == DiffWarningKind.GRADLE_VERSION_MISMATCH })
    }

    @Test
    fun `CI health delta flags cycles and project-authored explicit depends as hard regressions and api exposures as advisory`() {
        val base = makeSnapshot(":app:assembleDemoDebug")
        val withApi = base.copy(
            moduleEdges = base.moduleEdges + ModuleDependencyEdge(":core:model", ":core:common", "api", DependencyScope.MAIN),
            nodes = base.nodes + GraphNode(":core:common:jar", ":core:common", "org.gradle.api.tasks.bundling.Jar", 1, 0),
            edges = base.edges +
                GraphEdge(":core:model:jar", ":core:common:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, "api", true) +
                GraphEdge(":app:assemble", ":core:common:jar", EdgeType.TRANSFORM_BRIDGE, EdgeProvenance.INFERRED, "compileClasspath", true)
        )
        val apiReport = CiDiffReportGenerator.generate(base, withApi)
        assertFalse(apiReport.hasRegression)
        assertTrue(apiReport.hasApiExposureRegression)
        assertTrue(apiReport.markdown.contains("### Health Delta"))
        assertTrue(apiReport.markdown.contains("New `api` Exposures"))

        val withCycleAndExplicit = base.copy(
            nodes = base.nodes + GraphNode(":core:model:customLink", ":core:model", "com.acme.CustomLinkTask", 0, 1),
            moduleEdges = base.moduleEdges + ModuleDependencyEdge(":core:model", ":app", "implementation", DependencyScope.MAIN),
            edges = base.edges + GraphEdge(":core:model:customLink", ":app:assemble", EdgeType.EXPLICIT_DEPENDS, EdgeProvenance.OBSERVED, null, true)
        )
        val hardReport = CiDiffReportGenerator.generate(base, withCycleAndExplicit)
        assertTrue(hardReport.hasRegression)
        assertTrue(hardReport.healthDelta.addedModuleCycles.isNotEmpty())
        assertTrue(hardReport.healthDelta.addedProjectAuthoredExplicitDepends.isNotEmpty())
        assertTrue(hardReport.markdown.contains("Hard architecture regression detected"))
    }
}
