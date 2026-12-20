package dev.gwire.cli

import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.testing.test
import dev.gwire.cli.commands.ops.CacheDoctorCommand
import dev.gwire.cli.commands.ops.RunCommand
import dev.gwire.cli.commands.ops.TracesCommand
import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.cache.SnapshotExtractor
import dev.gwire.core.model.CollectorMetadata
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.TaskGraphSnapshot
import dev.gwire.core.trace.model.ConfigurationCacheOutcome
import dev.gwire.core.trace.model.ExecutionTrace
import dev.gwire.core.trace.model.SnapshotMatchKind
import dev.gwire.core.trace.model.TaskExecutionSpan
import dev.gwire.core.trace.model.TaskOutcome
import dev.gwire.core.trace.model.TraceMetadata
import dev.gwire.core.trace.store.TraceStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

class TraceCliTest {
    @TempDir
    lateinit var tempDir: Path

    private fun runCli(vararg args: String): Triple<Int, String, String> {
        val origOut = System.out
        val origErr = System.err
        val outBuf = ByteArrayOutputStream()
        val errBuf = ByteArrayOutputStream()
        return try {
            System.setOut(PrintStream(outBuf, true, Charsets.UTF_8))
            System.setErr(PrintStream(errBuf, true, Charsets.UTF_8))
            val res = WireCommand()
                .subcommands(RunCommand(), TracesCommand(), CacheDoctorCommand())
                .test(args.toList())
            Triple(
                res.statusCode,
                outBuf.toString(Charsets.UTF_8) + res.stdout,
                errBuf.toString(Charsets.UTF_8) + res.stderr
            )
        } finally {
            System.setOut(origOut)
            System.setErr(origErr)
        }
    }

    @Test
    fun `traces and cache-doctor report NO_TRACE_RECORDED when empty and pure json when populated`() {
        Files.writeString(tempDir.resolve("settings.gradle.kts"), "rootProject.name = \"trace-cli\"")
        Files.createDirectories(tempDir.resolve("gradle/wrapper"))
        Files.writeString(tempDir.resolve("gradle/wrapper/gradle-wrapper.properties"), "distributionUrl=gradle-9.9.2\n")

        val emptyJson = runCli("cache-doctor", "--json", "-p", tempDir.toString())
        assertEquals(0, emptyJson.first)
        val emptyObj = Json.parseToJsonElement(emptyJson.second).jsonObject
        assertEquals("UNAVAILABLE", emptyObj["status"]!!.jsonPrimitive.content)
        assertEquals("NO_TRACE_RECORDED", emptyObj["reason"]!!.jsonPrimitive.content)

        val emptyText = runCli("cache-doctor", "-p", tempDir.toString())
        assertNotEquals(0, emptyText.first)
        assertTrue(emptyText.third.contains("No execution trace found"))

        val fakeExtractor = SnapshotExtractor { _, tasks, _, _ ->
            TaskGraphSnapshot(
                schemaVersion = 1,
                collector = CollectorMetadata("9.9.2", "2.0.0", emptyList(), hooksFired = true),
                rootProject = "trace-cli",
                requestedTasks = tasks,
                modulePlugins = emptyMap(),
                moduleEdges = emptyList(),
                nodes = listOf(
                    GraphNode(":app:assemble", ":app", "DefaultTask", 0, 1),
                    GraphNode(":core:compileKotlin", ":core", "org.jetbrains.kotlin.gradle.tasks.KotlinCompile", 1, 0)
                ),
                edges = listOf(
                    GraphEdge(":app:assemble", ":core:compileKotlin", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, "implementation", true)
                )
            )
        }
        val cacheMgr = SnapshotCacheManager(projectDir = tempDir, extractor = fakeExtractor)
        val snap = cacheMgr.snapshot(listOf(":app:assemble"))

        val store = TraceStore(cacheMgr)
        store.save(
            ExecutionTrace(
                metadata = TraceMetadata(
                    traceId = "20261213-091000-aa11bb22",
                    snapshotId = null,
                    snapshotMatchKind = SnapshotMatchKind.NONE,
                    rootProject = "trace-cli",
                    recordedAt = "2026-12-13T09:10:00Z",
                    requestedTasks = listOf(":app:assemble"),
                    wallClockMs = 600L,
                    buildStartEpochMs = 1_000L,
                    buildEndEpochMs = 1_600L,
                    configurationCache = ConfigurationCacheOutcome.HIT,
                    succeeded = true
                ),
                tasks = listOf(
                    TaskExecutionSpan(":core:compileKotlin", ":core", 1_000L, 1_400L, 400L, TaskOutcome.EXECUTED, false, listOf("Input property 'src' file Main.kt has changed.")),
                    TaskExecutionSpan(":app:assemble", ":app", 1_400L, 1_600L, 200L, TaskOutcome.EXECUTED)
                )
            )
        )

        val tracesJson = runCli("traces", "--json", "-p", tempDir.toString())
        assertEquals(0, tracesJson.first)
        val tracesObj = Json.parseToJsonElement(tracesJson.second).jsonObject
        assertEquals(1, tracesObj["entries"]!!.jsonArray.size)

        // Unjoined text reports UNATTRIBUTED honestly
        val unjoinedText = runCli("cache-doctor", "-p", tempDir.toString())
        assertEquals(0, unjoinedText.first)
        assertTrue(unjoinedText.second.contains("UNATTRIBUTED"))

        // Explicit --snapshot joins cleanly and emits valid JSON on stdout
        val joinedJson = runCli("cache-doctor", "--snapshot", snap.configHash, "--json", "-p", tempDir.toString())
        assertEquals(0, joinedJson.first)
        val doctorPayload = Json.parseToJsonElement(joinedJson.second).jsonObject
        assertEquals("AVAILABLE", doctorPayload["status"]!!.jsonPrimitive.content)
        val rootCauses = doctorPayload["cacheDoctor"]!!.jsonObject["rootCauses"]!!.jsonArray
        assertEquals(":core:compileKotlin", rootCauses[0].jsonObject["taskPath"]!!.jsonPrimitive.content)
    }

    @Test
    fun `run rejects forbidden telemetry flags cleanly`() {
        Files.writeString(tempDir.resolve("settings.gradle.kts"), "rootProject.name = \"trace-cli\"")
        val res = runCli("run", ":app:assemble", "--arg", "--info", "-p", tempDir.toString())
        assertNotEquals(0, res.first)
        assertTrue(res.third.contains("--info"))
    }
}
