package dev.gwire.core

import dev.gwire.core.analysis.diff.ExecutedTaskRecord
import dev.gwire.core.analysis.diff.HappensBeforeVerifier
import dev.gwire.core.analysis.diff.VerificationMode
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.TaskGraphSnapshot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HappensBeforeVerifierTest {
    private fun sampleSnapshot(): TaskGraphSnapshot {
        return TaskGraphSnapshot(
            rootProject = "sample",
            requestedTasks = listOf(":app:assemble"),
            nodes = listOf(
                GraphNode(":app:assemble", ":app", "DefaultTask", 0, 1),
                GraphNode(":app:compile", ":app", "KotlinCompile", 1, 1),
                GraphNode(":lib:jar", ":lib", "Jar", 1, 1),
                GraphNode(":lib:compile", ":lib", "KotlinCompile", 1, 0)
            ),
            edges = listOf(
                GraphEdge(":app:assemble", ":app:compile", EdgeType.EXPLICIT_DEPENDS, EdgeProvenance.OBSERVED, null, false),
                GraphEdge(":app:compile", ":lib:jar", EdgeType.TRANSFORM_BRIDGE, EdgeProvenance.INFERRED, "compileClasspath", true),
                GraphEdge(":lib:jar", ":lib:compile", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, null, false)
            )
        )
    }

    @Test
    fun `same root valid execution satisfies node equality and happens-before ordering`() {
        val snap = sampleSnapshot()
        val executed = listOf(
            ExecutedTaskRecord(":lib:compile", 100L, 200L),
            ExecutedTaskRecord(":lib:jar", 200L, 250L),
            ExecutedTaskRecord(":app:compile", 260L, 400L),
            ExecutedTaskRecord(":app:assemble", 400L, 420L)
        )

        val report = HappensBeforeVerifier.verify(snap, executed, VerificationMode.SAME_ROOT)
        assertTrue(report.nodeSetValid)
        assertTrue(report.isConsistent)
        assertEquals(3, report.checkedEdgeCount)
        assertTrue(report.violations.isEmpty())
    }

    @Test
    fun `same root fails when static and executed node sets differ`() {
        val snap = sampleSnapshot()
        val missingExecuted = listOf(
            ExecutedTaskRecord(":lib:compile", 100L, 200L),
            ExecutedTaskRecord(":lib:jar", 200L, 250L),
            ExecutedTaskRecord(":app:compile", 260L, 400L)
        )

        val incompleteReport = HappensBeforeVerifier.verify(snap, missingExecuted, VerificationMode.SAME_ROOT)
        assertFalse(incompleteReport.nodeSetValid)
        assertFalse(incompleteReport.isConsistent)
        assertEquals(listOf(":app:assemble"), incompleteReport.unexecutedStaticNodes)

        val extraUnknown = missingExecuted + listOf(
            ExecutedTaskRecord(":app:assemble", 400L, 420L),
            ExecutedTaskRecord(":app:unexpected", 430L, 440L)
        )
        val extraReport = HappensBeforeVerifier.verify(snap, extraUnknown, VerificationMode.SAME_ROOT)
        assertFalse(extraReport.nodeSetValid)
        assertEquals(listOf(":app:unexpected"), extraReport.missingFromStatic)
    }

    @Test
    fun `sub root allows subset of static nodes and rejects unknown executed nodes`() {
        val snap = sampleSnapshot()
        val subRun = listOf(
            ExecutedTaskRecord(":lib:compile", 100L, 200L),
            ExecutedTaskRecord(":lib:jar", 200L, 250L)
        )
        val validSub = HappensBeforeVerifier.verify(snap, subRun, VerificationMode.SUB_ROOT)
        assertTrue(validSub.nodeSetValid)
        assertTrue(validSub.isConsistent)
        assertEquals(1, validSub.checkedEdgeCount)

        val invalidSub = HappensBeforeVerifier.verify(
            snap,
            subRun + ExecutedTaskRecord(":other:task", 260L, 300L),
            VerificationMode.SUB_ROOT
        )
        assertFalse(invalidSub.nodeSetValid)
        assertEquals(listOf(":other:task"), invalidSub.missingFromStatic)
    }

    @Test
    fun `catches timing violations across dependency edges with exact overlap`() {
        val snap = sampleSnapshot()
        val executed = listOf(
            ExecutedTaskRecord(":lib:compile", 100L, 220L),
            ExecutedTaskRecord(":lib:jar", 200L, 300L),
            ExecutedTaskRecord(":app:compile", 275L, 400L),
            ExecutedTaskRecord(":app:assemble", 390L, 450L)
        )

        val report = HappensBeforeVerifier.verify(snap, executed, VerificationMode.SAME_ROOT)
        assertTrue(report.nodeSetValid)
        assertFalse(report.isConsistent)
        assertEquals(3, report.violations.size)

        val vAssemble = report.violations.first { it.consumerTask == ":app:assemble" }
        assertEquals(EdgeType.EXPLICIT_DEPENDS, vAssemble.edgeType)
        assertEquals(10L, vAssemble.overlapMs)

        val vCompile = report.violations.first { it.consumerTask == ":app:compile" }
        assertEquals(EdgeType.TRANSFORM_BRIDGE, vCompile.edgeType)
        assertEquals(EdgeProvenance.INFERRED, vCompile.provenance)
        assertEquals(25L, vCompile.overlapMs)

        val vJar = report.violations.first { it.consumerTask == ":lib:jar" }
        assertEquals(EdgeType.ARTIFACT_BRIDGE, vJar.edgeType)
        assertEquals(20L, vJar.overlapMs)
    }

    @Test
    fun `ignores ORDERING_ONLY and FINALIZER edges during timing checks`() {
        val snap = TaskGraphSnapshot(
            rootProject = "sample",
            requestedTasks = listOf(":a"),
            nodes = listOf(
                GraphNode(":a", ":", "DefaultTask", 0, 0),
                GraphNode(":b", ":", "DefaultTask", 0, 0),
                GraphNode(":c", ":", "DefaultTask", 0, 0)
            ),
            edges = listOf(
                GraphEdge(":a", ":b", EdgeType.ORDERING_ONLY, EdgeProvenance.OBSERVED, null, false),
                GraphEdge(":a", ":c", EdgeType.FINALIZER, EdgeProvenance.OBSERVED, null, false)
            )
        )
        val executed = listOf(
            ExecutedTaskRecord(":a", 100L, 200L),
            ExecutedTaskRecord(":b", 150L, 250L),
            ExecutedTaskRecord(":c", 120L, 210L)
        )

        val report = HappensBeforeVerifier.verify(snap, executed, VerificationMode.SAME_ROOT)
        assertTrue(report.isConsistent)
        assertEquals(0, report.checkedEdgeCount)
        assertTrue(report.violations.isEmpty())
    }
}
