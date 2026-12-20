package dev.gwire.cli

import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.testing.test
import dev.gwire.cli.commands.ops.DiffCommand
import dev.gwire.cli.commands.ops.SnapshotCommand
import dev.gwire.cli.commands.query.SnapshotsCommand
import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.cache.SnapshotExtractor
import dev.gwire.core.model.CollectorMetadata
import dev.gwire.core.model.DependencyScope
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.ModuleDependencyEdge
import dev.gwire.core.model.SnapshotCodec
import dev.gwire.core.model.TaskGraphSnapshot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

class PhaseCDiffCliTest {
    @TempDir
    lateinit var tempDir: Path

    private fun sampleSnapshot(
        rootTask: String = ":app:assembleDemoDebug",
        shortSha: String = "abc1234",
        extraDebugModule: Boolean = false
    ): TaskGraphSnapshot {
        val nodes = mutableListOf(
            GraphNode(rootTask, ":app", "DefaultTask", 0, 1),
            GraphNode(":core:model:jar", ":core:model", "org.gradle.api.tasks.bundling.Jar", 1, 0)
        )
        val edges = mutableListOf(
            GraphEdge(rootTask, ":core:model:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, "implementation", true)
        )
        val moduleEdges = mutableListOf(
            ModuleDependencyEdge(":app", ":core:model", "implementation", DependencyScope.MAIN)
        )
        if (extraDebugModule) {
            nodes += GraphNode(":feature:debugkit:jar", ":feature:debugkit", "org.gradle.api.tasks.bundling.Jar", 1, 0)
            edges += GraphEdge(rootTask, ":feature:debugkit:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, "implementation", true)
            moduleEdges += ModuleDependencyEdge(":app", ":feature:debugkit", "implementation", DependencyScope.MAIN)
        }
        return TaskGraphSnapshot(
            schemaVersion = 1,
            generatedAt = "2026-12-05T01:00:00Z",
            collector = CollectorMetadata(
                gradleVersion = "9.9.2",
                extractorVersion = "2.0.0",
                flags = emptyList(),
                hooksFired = true,
                gitBranch = "main",
                gitShortSha = shortSha
            ),
            rootProject = "sample-ci",
            requestedTasks = listOf(rootTask),
            modulePlugins = mapOf(":app" to listOf("com.android.application"), ":core:model" to listOf("org.jetbrains.kotlin.jvm")),
            moduleEdges = moduleEdges,
            nodes = nodes,
            edges = edges
        )
    }

    private fun runDiffCli(vararg args: String): Triple<Int, String, String> {
        val origOut = System.out
        val origErr = System.err
        val outBuf = ByteArrayOutputStream()
        val errBuf = ByteArrayOutputStream()
        return try {
            System.setOut(PrintStream(outBuf, true, Charsets.UTF_8))
            System.setErr(PrintStream(errBuf, true, Charsets.UTF_8))
            val res = WireCommand().subcommands(SnapshotCommand(), SnapshotsCommand(), DiffCommand()).test(args.toList())
            Triple(res.statusCode, outBuf.toString(Charsets.UTF_8) + res.stdout, errBuf.toString(Charsets.UTF_8) + res.stderr)
        } finally {
            System.setOut(origOut)
            System.setErr(origErr)
        }
    }

    @Test
    fun `diff ci emits deterministic markdown enforces thresholds and fail-on-regression exit code`() {
        Files.writeString(tempDir.resolve("settings.gradle.kts"), "rootProject.name = \"sample-ci\"")
        val baseFile = tempDir.resolve("base.json")
        val currFile = tempDir.resolve("curr.json")
        Files.writeString(baseFile, SnapshotCodec.encode(sampleSnapshot(extraDebugModule = false)))
        Files.writeString(currFile, SnapshotCodec.encode(sampleSnapshot(extraDebugModule = true)))

        val ciRun1 = runDiffCli("diff", baseFile.toString(), "-s", currFile.toString(), "--ci", "-p", tempDir.toString())
        val ciRun2 = runDiffCli("diff", baseFile.toString(), "-s", currFile.toString(), "--ci", "-p", tempDir.toString())
        assertEquals(0, ciRun1.first)
        assertEquals(ciRun1.second, ciRun2.second)
        assertTrue(ciRun1.second.contains("## gwire Dependency Graph Diff"))
        assertTrue(ciRun1.second.contains("Added Module Couplings (1)"))

        val gated = runDiffCli(
            "diff", baseFile.toString(), "-s", currFile.toString(),
            "--ci", "--min-edge-delta", "5", "--fail-on-regression", "-p", tempDir.toString()
        )
        assertEquals(0, gated.first)
        assertTrue(gated.second.contains("below configured noise threshold"))

        // Adding a normal module is not a hard regression (exit 0).
        val normalAdd = runDiffCli(
            "diff", baseFile.toString(), "-s", currFile.toString(),
            "--ci", "--fail-on-regression", "-p", tempDir.toString()
        )
        assertEquals(0, normalAdd.first)

        // Adding a cycle + project-authored cross-module EXPLICIT_DEPENDS triggers hard regression (exit 2).
        val badCurr = sampleSnapshot(extraDebugModule = false).copy(
            nodes = sampleSnapshot(extraDebugModule = false).nodes + GraphNode(":core:model:customLink", ":core:model", "com.acme.CustomLinkTask", 0, 1),
            moduleEdges = listOf(
                ModuleDependencyEdge(":app", ":core:model", "implementation", DependencyScope.MAIN),
                ModuleDependencyEdge(":core:model", ":app", "implementation", DependencyScope.MAIN)
            ),
            edges = listOf(
                GraphEdge(":app:assembleDemoDebug", ":core:model:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, "implementation", true),
                GraphEdge(":core:model:customLink", ":app:assembleDemoDebug", EdgeType.EXPLICIT_DEPENDS, EdgeProvenance.OBSERVED, null, true)
            )
        )
        val badFile = tempDir.resolve("bad.json")
        Files.writeString(badFile, SnapshotCodec.encode(badCurr))
        val regressed = runDiffCli(
            "diff", baseFile.toString(), "-s", badFile.toString(),
            "--ci", "--fail-on-regression", "-p", tempDir.toString()
        )
        assertEquals(2, regressed.first)

        // Adding an api exposure only fails when --fail-on-api-exposure is enabled.
        val apiCurr = sampleSnapshot(extraDebugModule = false).copy(
            nodes = sampleSnapshot(extraDebugModule = false).nodes + GraphNode(":core:common:jar", ":core:common", "org.gradle.api.tasks.bundling.Jar", 1, 0),
            moduleEdges = listOf(
                ModuleDependencyEdge(":app", ":core:model", "implementation", DependencyScope.MAIN),
                ModuleDependencyEdge(":core:model", ":core:common", "api", DependencyScope.MAIN)
            ),
            edges = sampleSnapshot(extraDebugModule = false).edges +
                GraphEdge(":core:model:jar", ":core:common:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, "api", true) +
                GraphEdge(":app:assembleDemoDebug", ":core:common:jar", EdgeType.TRANSFORM_BRIDGE, EdgeProvenance.INFERRED, "compileClasspath", true)
        )
        val apiFile = tempDir.resolve("api.json")
        Files.writeString(apiFile, SnapshotCodec.encode(apiCurr))
        assertEquals(0, runDiffCli("diff", baseFile.toString(), "-s", apiFile.toString(), "--ci", "--fail-on-regression", "-p", tempDir.toString()).first)
        assertEquals(2, runDiffCli("diff", baseFile.toString(), "-s", apiFile.toString(), "--ci", "--fail-on-api-exposure", "-p", tempDir.toString()).first)
    }

    @Test
    fun `snapshots command lists cached snapshots cleanly`() {
        Files.writeString(tempDir.resolve("settings.gradle.kts"), "rootProject.name = \"sample-ci\"")
        val snap = sampleSnapshot()
        SnapshotCacheManager(projectDir = tempDir, extractor = { _, _, _, _ -> snap })
            .snapshot(listOf(":app:assembleDemoDebug"))
        val textRes = runDiffCli("snapshots", "-p", tempDir.toString())
        assertEquals(0, textRes.first)
        assertTrue(textRes.second.contains("Cached Snapshots (1)"))
        assertTrue(textRes.second.contains(":app:assembleDemoDebug"))
        val jsonRes = runDiffCli("snapshots", "--json", "-p", tempDir.toString())
        assertEquals(0, jsonRes.first)
        assertTrue(jsonRes.second.contains("\"snapshots\""))
    }

    @Test
    fun `diff variants compares cached variant snapshots cleanly without polluting stdout`() {
        Files.writeString(tempDir.resolve("settings.gradle.kts"), "rootProject.name = \"sample-ci\"")
        val fakeExtractor = SnapshotExtractor { _, tasks, _, _ ->
            if (tasks.single().contains("Debug")) sampleSnapshot(":app:assembleDemoDebug", extraDebugModule = true)
            else sampleSnapshot(":app:assembleProdRelease", extraDebugModule = false)
        }
        val manager = SnapshotCacheManager(projectDir = tempDir, extractor = fakeExtractor)
        manager.snapshot(listOf(":app:assembleProdRelease"))
        manager.snapshot(listOf(":app:assembleDemoDebug"))

        val mdRun = runDiffCli(
            "diff", "--variants", ":app:assembleProdRelease", ":app:assembleDemoDebug",
            "--format", "markdown", "-p", tempDir.toString()
        )
        assertEquals(0, mdRun.first)
        assertTrue(mdRun.second.contains("## gwire Variant Comparison"))
        assertTrue(mdRun.second.contains(":feature:debugkit"))
        assertFalse(mdRun.second.contains("extracting"))

        val badRef = runDiffCli("diff", "--base-ref", "nonexistent-ref-xyz", "-s", tempDir.resolve("missing.json").toString(), "-p", tempDir.toString())
        assertNotEquals(0, badRef.first)
    }
}
