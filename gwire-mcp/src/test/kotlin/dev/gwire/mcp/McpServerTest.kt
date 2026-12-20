package dev.gwire.mcp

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
import dev.gwire.core.trace.model.ConfigurationCacheOutcome
import dev.gwire.core.trace.model.ExecutionTrace
import dev.gwire.core.trace.model.ProjectConfigSpan
import dev.gwire.core.trace.model.SnapshotMatchKind
import dev.gwire.core.trace.model.TaskExecutionSpan
import dev.gwire.core.trace.model.TaskOutcome
import dev.gwire.core.trace.model.TraceMetadata
import dev.gwire.core.trace.model.TransformExecutionSpan
import dev.gwire.core.trace.store.TraceStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.BufferedReader
import java.io.PrintWriter
import java.io.StringReader
import java.io.StringWriter
import java.nio.file.Files
import java.nio.file.Path

class McpServerTest {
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

    @Test
    fun `mcp server handles initialize tools list calls error codes and malformed-line resilience`() {
        Files.writeString(tempDir.resolve("settings.gradle.kts"), "rootProject.name = \"sample-mcp\"")
        Files.createDirectories(tempDir.resolve("app"))
        Files.writeString(tempDir.resolve("app/build.gradle.kts"), "dependencies { implementation(project(\":core:model\")) }")
        val snapFile = tempDir.resolve("snapshot.json")
        Files.writeString(snapFile, SnapshotCodec.encode(sampleSnapshot(extraDebugModule = true)))

        val requests = listOf(
            """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2024-11-05"}}""",
            """{"jsonrpc":"2.0","method":"notifications/initialized"}""",
            """{"jsonrpc":"2.0","id":2,"method":"tools/list"}""",
            """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"gwire_health","arguments":{"limit":1}}}""",
            """{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"gwire_source_location","arguments":{"fromModule":":app","toModule":":core:model"}}}""",
            """{"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"gwire_explain","arguments":{"target":":core:model"}}}""",
            """{"jsonrpc":"2.0","id":6,"method":"unknown/method"}""",
            """{"jsonrpc":"2.0","id":7,"method":"tools/call","params":{"name":"gwire_why","arguments":{}}}""",
            """not valid json at all!""",
            """{"jsonrpc":"2.0","id":8,"method":"ping"}"""
        ).joinToString("\n")

        val outWriter = StringWriter()
        val errWriter = StringWriter()
        val server = McpStdioServer(
            input = BufferedReader(StringReader(requests)),
            output = PrintWriter(outWriter),
            err = PrintWriter(errWriter),
            dispatcher = McpToolDispatcher(projectDir = tempDir, snapshotFile = snapFile)
        )
        server.run()

        val lines = outWriter.toString().trim().lines()
        assertEquals(9, lines.size) // notification produces zero output

        val initResp = Json.parseToJsonElement(lines[0]).jsonObject
        assertEquals("2024-11-05", initResp["result"]!!.jsonObject["protocolVersion"]!!.jsonPrimitive.content)

        val toolsResp = Json.parseToJsonElement(lines[1]).jsonObject
        assertEquals(12, toolsResp["result"]!!.jsonObject["tools"]!!.jsonArray.size)

        val healthPayload = toolsResp(lines[2])
        assertEquals(1, healthPayload["mcpSchemaVersion"]!!.jsonPrimitive.int)
        assertEquals("UNAVAILABLE", healthPayload["configurationAvoidance"]!!.jsonObject["status"]!!.jsonPrimitive.content)
        assertEquals("LEGACY_EXTRACTOR", healthPayload["configurationAvoidance"]!!.jsonObject["reason"]!!.jsonPrimitive.content)
        assertTrue(healthPayload["configurationAvoidance"]!!.jsonObject["detail"]!!.jsonPrimitive.content.contains("extractorVersion"))
        assertTrue(healthPayload.containsKey("layerObservations"))

        val srcPayload = toolsResp(lines[3])
        assertEquals("FOUND_DIRECT", srcPayload["status"]!!.jsonPrimitive.content)

        val explainPayload = toolsResp(lines[4])
        assertEquals("MODULE", explainPayload["kind"]!!.jsonPrimitive.content)

        val methodNotFound = Json.parseToJsonElement(lines[5]).jsonObject
        assertEquals(-32601, methodNotFound["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

        val invalidParams = Json.parseToJsonElement(lines[6]).jsonObject
        assertEquals(-32602, invalidParams["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)

        val parseErr = Json.parseToJsonElement(lines[7]).jsonObject
        assertEquals(-32700, parseErr["error"]!!.jsonObject["code"]!!.jsonPrimitive.int)
        assertTrue(errWriter.toString().contains("Parse error"))

        val pingAfterGarbage = Json.parseToJsonElement(lines[8]).jsonObject
        assertEquals(8, pingAfterGarbage["id"]!!.jsonPrimitive.int)
        assertTrue(pingAfterGarbage.containsKey("result"))
    }

    @Test
    fun `mcp modules why blast_radius and diff respect limit bounds and mcpSchemaVersion`() {
        Files.writeString(tempDir.resolve("settings.gradle.kts"), "rootProject.name = \"sample-mcp\"")
        val baseSnap = sampleSnapshot(extraDebugModule = false)
        val currSnap = sampleSnapshot(extraDebugModule = true)
        val fakeExtractor = SnapshotExtractor { _, _, _, _ -> baseSnap }
        val mgr = SnapshotCacheManager(projectDir = tempDir, extractor = fakeExtractor)
        val baseRes = mgr.snapshot(listOf(":app:assembleDemoDebug"))
        val currFile = tempDir.resolve("curr.json")
        Files.writeString(currFile, SnapshotCodec.encode(currSnap))

        val requests = listOf(
            """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"gwire_modules","arguments":{"namespace":":feature","limit":1}}}""",
            """{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"gwire_why","arguments":{"target":":feature:debugkit:jar"}}}""",
            """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"gwire_blast_radius","arguments":{"target":":core:model","granularity":"module"}}}""",
            """{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"gwire_diff","arguments":{"baselineSnapshotId":"${baseRes.configHash}","limit":1}}}"""
        ).joinToString("\n")

        val outWriter = StringWriter()
        McpStdioServer(
            input = BufferedReader(StringReader(requests)),
            output = PrintWriter(outWriter),
            err = PrintWriter(StringWriter()),
            dispatcher = McpToolDispatcher(projectDir = tempDir, snapshotFile = currFile)
        ).run()

        val lines = outWriter.toString().trim().lines()
        assertEquals(4, lines.size)

        val modPayload = toolsResp(lines[0])
        assertEquals(1, modPayload["mcpSchemaVersion"]!!.jsonPrimitive.int)
        assertEquals(1, modPayload["modules"]!!.jsonObject["items"]!!.jsonArray.size)

        val whyPayload = toolsResp(lines[1])
        assertEquals(1, whyPayload["mcpSchemaVersion"]!!.jsonPrimitive.int)
        assertTrue(whyPayload["toExists"]!!.jsonPrimitive.content.toBoolean())

        val blastPayload = toolsResp(lines[2])
        assertEquals(1, blastPayload["mcpSchemaVersion"]!!.jsonPrimitive.int)
        assertTrue(blastPayload["targetExists"]!!.jsonPrimitive.content.toBoolean())

        val diffPayload = toolsResp(lines[3])
        assertEquals(1, diffPayload["mcpSchemaVersion"]!!.jsonPrimitive.int)
        assertEquals(1, diffPayload["cascadingEntryEdges"]!!.jsonObject["totalCount"]!!.jsonPrimitive.int)
    }

    @Test
    fun `mcp trace_summary and cache_doctor return UNAVAILABLE when empty and bounded AVAILABLE payloads when recorded`() {
        val emptyProj = tempDir.resolve("empty-trace-proj")
        Files.createDirectories(emptyProj)
        Files.writeString(emptyProj.resolve("settings.gradle.kts"), "rootProject.name = \"empty\"")

        val emptyReqs = listOf(
            """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"gwire_trace_summary","arguments":{}}}""",
            """{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"gwire_cache_doctor","arguments":{}}}"""
        ).joinToString("\n")
        val emptyOut = StringWriter()
        McpStdioServer(
            input = BufferedReader(StringReader(emptyReqs)),
            output = PrintWriter(emptyOut),
            err = PrintWriter(StringWriter()),
            dispatcher = McpToolDispatcher(projectDir = emptyProj)
        ).run()
        val emptyLines = emptyOut.toString().trim().lines()
        assertEquals(2, emptyLines.size)
        for (line in emptyLines) {
            val payload = toolsResp(line)
            assertEquals(1, payload["mcpSchemaVersion"]!!.jsonPrimitive.int)
            assertEquals("UNAVAILABLE", payload["status"]!!.jsonPrimitive.content)
            assertEquals("NO_TRACE_RECORDED", payload["reason"]!!.jsonPrimitive.content)
        }

        // Now record a trace joined against cached snapshot
        val projDir = tempDir.resolve("with-trace")
        Files.createDirectories(projDir)
        Files.writeString(projDir.resolve("settings.gradle.kts"), "rootProject.name = \"sample-ci\"")
        val snap = sampleSnapshot(extraDebugModule = true)
        val mgr = SnapshotCacheManager(projectDir = projDir, extractor = { _, _, _, _ -> snap })
        val snapRes = mgr.snapshot(listOf(":app:assembleDemoDebug"))

        TraceStore(mgr).save(
            ExecutionTrace(
                metadata = TraceMetadata(
                    traceId = "20261213-092000-cafebabe",
                    snapshotId = snapRes.configHash,
                    snapshotMatchKind = SnapshotMatchKind.LATEST_REQUEST_MATCH,
                    configHash = snapRes.configHash,
                    rootProject = "sample-ci",
                    recordedAt = "2026-12-13T09:20:00Z",
                    requestedTasks = listOf(":app:assembleDemoDebug"),
                    wallClockMs = 700L,
                    buildStartEpochMs = 1_000L,
                    buildEndEpochMs = 1_700L,
                    configurationCache = ConfigurationCacheOutcome.HIT,
                    succeeded = true
                ),
                tasks = listOf(
                    TaskExecutionSpan(":core:model:jar", ":core:model", 1_000L, 1_500L, 500L, TaskOutcome.EXECUTED, false, listOf("Value of input property 'foo' has changed.")),
                    TaskExecutionSpan(":feature:debugkit:jar", ":feature:debugkit", 1_000L, 1_200L, 200L, TaskOutcome.UP_TO_DATE),
                    TaskExecutionSpan(":app:assembleDemoDebug", ":app", 1_500L, 1_700L, 200L, TaskOutcome.EXECUTED)
                ),
                transforms = listOf(TransformExecutionSpan("DexingTransform", "classes.jar", 1_100L, 1_250L, 150L, true)),
                projectConfigs = listOf(ProjectConfigSpan(":app", 100L, 420L, 320L, true))
            )
        )

        val traceReqs = listOf(
            """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"gwire_trace_summary","arguments":{"limit":1}}}""",
            """{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"gwire_cache_doctor","arguments":{"limit":5}}}""",
            """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"gwire_list_snapshots","arguments":{}}}""",
            """{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"gwire_list_traces","arguments":{}}}""",
            """{"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"gwire_hotspots","arguments":{"limit":5}}}""",
            """{"jsonrpc":"2.0","id":6,"method":"tools/call","params":{"name":"gwire_explain","arguments":{"target":":core:model:jar"}}}""",
            """{"jsonrpc":"2.0","id":7,"method":"tools/call","params":{"name":"gwire_modules","arguments":{"forRoot":":app:nonexistentRoot"}}}"""
        ).joinToString("\n")
        val traceOut = StringWriter()
        McpStdioServer(
            input = BufferedReader(StringReader(traceReqs)),
            output = PrintWriter(traceOut),
            err = PrintWriter(StringWriter()),
            dispatcher = McpToolDispatcher(projectDir = projDir)
        ).run()
        val traceLines = traceOut.toString().trim().lines()
        assertEquals(7, traceLines.size)

        val summaryPayload = toolsResp(traceLines[0])
        assertEquals(1, summaryPayload["mcpSchemaVersion"]!!.jsonPrimitive.int)
        assertEquals("AVAILABLE", summaryPayload["status"]!!.jsonPrimitive.content)
        assertEquals(1, summaryPayload["slowestTasks"]!!.jsonObject["items"]!!.jsonArray.size)
        assertEquals(3, summaryPayload["slowestTasks"]!!.jsonObject["totalCount"]!!.jsonPrimitive.int)
        assertEquals(700, summaryPayload["runtimeCriticalPath"]!!.jsonObject["criticalPathMs"]!!.jsonPrimitive.int)
        assertEquals(1, summaryPayload["topTransforms"]!!.jsonObject["totalCount"]!!.jsonPrimitive.int)
        assertEquals(1, summaryPayload["projectConfigurations"]!!.jsonObject["totalCount"]!!.jsonPrimitive.int)

        val doctorPayload = toolsResp(traceLines[1])
        assertEquals(1, doctorPayload["mcpSchemaVersion"]!!.jsonPrimitive.int)
        assertEquals("AVAILABLE", doctorPayload["status"]!!.jsonPrimitive.content)
        val roots = doctorPayload["rootCauses"]!!.jsonObject["items"]!!.jsonArray
        assertEquals(1, roots.size)
        assertEquals(":core:model:jar", roots[0].jsonObject["taskPath"]!!.jsonPrimitive.content)
        assertEquals(700, roots[0].jsonObject["cascadingWorkMs"]!!.jsonPrimitive.int)
        assertTrue(roots[0].jsonObject["executionReasons"]!!.jsonObject["items"]!!.jsonArray.isNotEmpty())
        assertTrue(roots[0].jsonObject["sampleDownstreamTasks"]!!.jsonObject["items"]!!.jsonArray.isNotEmpty())
        assertTrue(doctorPayload.containsKey("unattributedExecuted"))

        assertEquals(1, toolsResp(traceLines[2])["snapshots"]!!.jsonObject["totalCount"]!!.jsonPrimitive.int)
        assertEquals(1, toolsResp(traceLines[3])["traces"]!!.jsonObject["totalCount"]!!.jsonPrimitive.int)
        assertEquals("STATIC_HOP_COUNT", toolsResp(traceLines[4])["longestDependencyChain"]!!.jsonObject["metricKind"]!!.jsonPrimitive.content)
        assertEquals("EXECUTED", toolsResp(traceLines[5])["liveSpan"]!!.jsonObject["outcome"]!!.jsonPrimitive.content)
        val mismatchErr = toolsResp(traceLines[6])["error"]!!.jsonPrimitive.content
        assertTrue(mismatchErr.contains("gwire_list_snapshots"))

        // Cold empty project gives gwire snapshot command hint.
        val emptySnapOut = StringWriter()
        McpStdioServer(
            input = BufferedReader(StringReader("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"gwire_modules","arguments":{}}}""")),
            output = PrintWriter(emptySnapOut),
            err = PrintWriter(StringWriter()),
            dispatcher = McpToolDispatcher(projectDir = emptyProj)
        ).run()
        assertTrue(toolsResp(emptySnapOut.toString().trim())["error"]!!.jsonPrimitive.content.contains("gwire snapshot"))
    }

    private fun toolsResp(line: String) =
        Json.parseToJsonElement(line).jsonObject["result"]!!.jsonObject["structuredContent"]!!.jsonObject
}
