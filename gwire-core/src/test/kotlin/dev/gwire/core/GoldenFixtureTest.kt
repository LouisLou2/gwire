package dev.gwire.core

import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.SnapshotCodec
import dev.gwire.core.model.TaskGraphSnapshot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GoldenFixtureTest {
    private fun loadFixture(name: String): TaskGraphSnapshot {
        val stream = requireNotNull(javaClass.getResourceAsStream("/fixtures/$name")) {
            "Missing fixture: $name"
        }
        return SnapshotCodec.decode(stream.bufferedReader().readText())
    }

    @Test
    fun `verify demo debug golden fixture invariants and variant alignment`() {
        val snapshot = loadFixture("nia-demo-debug.json")
        assertEquals(1, snapshot.schemaVersion)
        assertNull(snapshot.generatedAt)
        assertNull(snapshot.collector)
        assertTrue(snapshot.nodes.size > 600)

        val inferredTransformEdges = snapshot.edges.filter { it.type == EdgeType.TRANSFORM_BRIDGE }
        assertTrue(inferredTransformEdges.isNotEmpty())
        assertTrue(inferredTransformEdges.all { it.provenance == EdgeProvenance.INFERRED })

        // 验证变体严格对齐：demoDebug 任务绝不能连上 release 或 benchmark 配置
        val appDemoDebugEdges = inferredTransformEdges.filter { it.from.startsWith(":app:") }
        assertTrue(appDemoDebugEdges.all { it.configName?.startsWith("demoDebug") == true })
    }

    @Test
    fun `verify prod release and coupled fixtures remain schema v1 compatible`() {
        val baseline = loadFixture("nia-demo-debug.json")
        val coupled = loadFixture("nia-demo-debug-coupled.json")
        val release = loadFixture("nia-prod-release.json")

        assertTrue(release.nodes.size > 600)
        val addedEdges = coupled.edges.toSet() - baseline.edges.toSet()
        assertTrue(addedEdges.any { it.from.startsWith(":feature:foryou:impl:") && it.to.startsWith(":feature:search:impl:") })
    }
}
