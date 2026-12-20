package dev.gwire.core

import dev.gwire.core.analysis.diff.GraphDiffer
import dev.gwire.core.analysis.graph.NodeExplainer
import dev.gwire.core.analysis.query.PathEndpointKind
import dev.gwire.core.analysis.query.PathFinder
import dev.gwire.core.model.CollectorMetadata
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.ModuleDependencyEdge
import dev.gwire.core.model.SnapshotCodec
import dev.gwire.core.model.TaskGraphSnapshot
import dev.gwire.core.model.UnsupportedSchemaException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AnalysisEngineTest {
    private fun loadFixture(name: String): TaskGraphSnapshot {
        val stream = requireNotNull(javaClass.getResourceAsStream("/fixtures/$name")) {
            "Missing fixture: $name"
        }
        return SnapshotCodec.decode(stream.bufferedReader().readText())
    }

    @Test
    fun `path finder locates shortest and multiple paths quickly on golden fixture`() {
        val snapshot = loadFixture("nia-demo-debug.json")
        val startNanos = System.nanoTime()
        val shortest = PathFinder.findPaths(snapshot, ":core:model:jar")
        val allPaths = PathFinder.findPaths(snapshot, ":core:model:jar", all = true, maxPaths = 5)
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000

        assertTrue(shortest.targetExists)
        assertEquals(1, shortest.paths.size)
        assertEquals(":app:assembleDemoDebug", shortest.paths.first().first().edge.from)
        assertEquals(":core:model:jar", shortest.paths.first().last().edge.to)

        assertTrue(allPaths.paths.size >= 2)
        assertTrue(elapsedMs < 200, "PathFinder took ${elapsedMs}ms")
    }

    @Test
    fun `path finder attributes cross-module edges without configName from moduleEdges`() {
        val snapshot = TaskGraphSnapshot(
            rootProject = "sample",
            requestedTasks = listOf(":app:build"),
            moduleEdges = listOf(
                ModuleDependencyEdge(":app", ":lib", "implementation"),
                ModuleDependencyEdge(":app", ":lib", "compileClasspath")
            ),
            nodes = listOf(
                GraphNode(":app:build", ":app", "DefaultTask", inDegree = 0, outDegree = 1),
                GraphNode(":lib:jar", ":lib", "Jar", inDegree = 1, outDegree = 0)
            ),
            edges = listOf(
                GraphEdge(
                    from = ":app:build",
                    to = ":lib:jar",
                    type = EdgeType.ARTIFACT_BRIDGE,
                    provenance = EdgeProvenance.OBSERVED,
                    configName = null,
                    isCrossModule = true
                )
            )
        )

        val result = PathFinder.findPaths(snapshot, ":lib:jar")
        assertEquals(1, result.paths.size)
        val step = result.paths.first().single()
        assertEquals(listOf("compileClasspath", "implementation"), step.moduleConfigs)
    }

    @Test
    fun `graph differ detects coupled changes and emits collector provenance warnings`() {
        val baseline = loadFixture("nia-demo-debug.json")
        val coupled = loadFixture("nia-demo-debug-coupled.json")

        val diff = GraphDiffer.diff(baseline, coupled)
        assertFalse(diff.isEmpty)
        assertTrue(diff.structuredWarnings.size == 2)
        assertTrue(diff.addedEdges.any { it.from.startsWith(":feature:foryou:impl:") && it.to.startsWith(":feature:search:impl:") })

        val v8 = baseline.copy(collector = CollectorMetadata("8.14.3", "1.0.0", emptyList()))
        val v9 = baseline.copy(collector = CollectorMetadata("9.9.2", "1.1.0", emptyList()))
        val versionDiff = GraphDiffer.diff(v8, v9)
        assertTrue(versionDiff.isEmpty)
        assertEquals(2, versionDiff.structuredWarnings.size)
    }

    @Test
    fun `node explainer returns incoming outgoing edges and module plugins`() {
        val snapshot = TaskGraphSnapshot(
            rootProject = "sample",
            requestedTasks = listOf(":app:build"),
            modulePlugins = mapOf(":lib" to listOf("org.jetbrains.kotlin.jvm")),
            moduleEdges = listOf(ModuleDependencyEdge(":app", ":lib", "implementation")),
            nodes = listOf(
                GraphNode(":app:build", ":app", "DefaultTask", inDegree = 0, outDegree = 1),
                GraphNode(":lib:jar", ":lib", "Jar", inDegree = 1, outDegree = 0)
            ),
            edges = listOf(
                GraphEdge(
                    from = ":app:build",
                    to = ":lib:jar",
                    type = EdgeType.EXPLICIT_DEPENDS,
                    provenance = EdgeProvenance.DECLARED,
                    configName = "implementation",
                    isCrossModule = true
                )
            )
        )

        val explanation = NodeExplainer.explain(snapshot, ":lib:jar")
        assertNotNull(explanation.node)
        assertEquals(listOf("org.jetbrains.kotlin.jvm"), explanation.modulePlugins)
        assertEquals(1, explanation.incomingEdges.size)
        assertEquals(EdgeProvenance.DECLARED, explanation.incomingEdges.first().edge.provenance)
        assertTrue(explanation.outgoingEdges.isEmpty())
    }

    @Test
    fun `snapshot codec throws UnsupportedSchemaException for incompatible schema`() {
        val badJson = """{"schemaVersion": 99, "rootProject": "x", "requestedTasks": [], "nodes": [], "edges": [], "futureField": true}"""
        val ex = assertThrows(UnsupportedSchemaException::class.java) {
            SnapshotCodec.decode(badJson)
        }
        assertEquals(99, ex.foundVersion)
        assertTrue(ex.message!!.contains("v99"))
    }

    @Test
    fun `path finder supports arbitrary two-node and module-level from-to path queries`() {
        val snapshot = loadFixture("nia-demo-debug.json")

        val taskToTask = PathFinder.findPathBetween(snapshot, ":app:compileDemoDebugKotlin", ":core:model:jar")
        assertTrue(taskToTask.fromExists && taskToTask.toExists)
        assertEquals(PathEndpointKind.TASK, taskToTask.fromKind)
        assertEquals(PathEndpointKind.TASK, taskToTask.toKind)
        assertTrue(taskToTask.paths.isNotEmpty())
        assertEquals(":app:compileDemoDebugKotlin", taskToTask.paths.first().first().edge.from)
        assertEquals(":core:model:jar", taskToTask.paths.first().last().edge.to)

        val modToTask = PathFinder.findPathBetween(snapshot, ":feature:foryou:impl", ":core:model:jar")
        assertEquals(PathEndpointKind.MODULE, modToTask.fromKind)
        assertTrue(modToTask.paths.isNotEmpty())
        assertTrue(modToTask.paths.first().first().edge.from.startsWith(":feature:foryou:impl:"))

        val defaultFromRoots = PathFinder.findPathBetween(snapshot, null, ":core:model")
        assertEquals(PathEndpointKind.ROOTS, defaultFromRoots.fromKind)
        assertEquals(PathEndpointKind.MODULE, defaultFromRoots.toKind)
        assertTrue(defaultFromRoots.paths.isNotEmpty())

        val missing = PathFinder.findPathBetween(snapshot, ":does:not:exist", ":core:model:jar")
        assertFalse(missing.fromExists)
        assertTrue(missing.paths.isEmpty())
    }
}
