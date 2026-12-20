package dev.gwire.server

import dev.gwire.core.cache.SnapshotCacheManager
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
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path

class UiTraceRoutesTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `trace endpoints flip capabilities serve reports and enforce isSafeTraceId guards`() {
        val projectDir = tempDir.resolve("proj")
        Files.createDirectories(projectDir.resolve("gradle/wrapper"))
        Files.writeString(projectDir.resolve("settings.gradle.kts"), "rootProject.name = \"trace-srv\"\n")
        Files.writeString(projectDir.resolve("gradle/wrapper/gradle-wrapper.properties"), "distributionUrl=gradle-9.9.2\n")

        val snap = TaskGraphSnapshot(
            schemaVersion = 1,
            collector = CollectorMetadata("9.9.2", "2.0.0", emptyList(), hooksFired = true),
            rootProject = "trace-srv",
            requestedTasks = listOf(":app:build"),
            modulePlugins = emptyMap(),
            moduleEdges = emptyList(),
            nodes = listOf(
                GraphNode(":app:build", ":app", "DefaultTask", 0, 1),
                GraphNode(":core:compileKotlin", ":core", "org.jetbrains.kotlin.gradle.tasks.KotlinCompile", 1, 0)
            ),
            edges = listOf(
                GraphEdge(":app:build", ":core:compileKotlin", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, "implementation", true)
            )
        )
        val manager = SnapshotCacheManager(
            projectDir = projectDir,
            extractor = { _, _, _, _ -> snap },
            userHomeDir = tempDir.resolve("home")
        )
        val initial = manager.snapshot(listOf(":app:build"))
        val server = GwireUiServer(
            cacheManager = manager,
            initialResolution = initial,
            prefsStore = UiPreferencesStore(tempDir.resolve("ui-prefs.json"))
        )
        server.start()
        try {
            val client = HttpClient.newHttpClient()
            val base = "http://127.0.0.1:${server.port}"

            fun get(path: String): HttpResponse<String> = client.send(
                HttpRequest.newBuilder(URI.create("$base$path"))
                    .header("X-Gwire-Token", server.token)
                    .GET()
                    .build(),
                HttpResponse.BodyHandlers.ofString()
            )

            // 1. Before trace: capabilities must honestly report UNAVAILABLE / NO_TRACE_RECORDED
            val beforeSnap = Json.parseToJsonElement(get("/api/snapshot").body()).jsonObject
            assertTrue(beforeSnap["traces"]!!.jsonArray.isEmpty())
            val beforeCaps = beforeSnap["capabilities"]!!.jsonObject
            assertFalse(beforeCaps["execution_trace"]!!.jsonObject["available"]!!.jsonPrimitive.boolean)
            assertEquals("NO_TRACE_RECORDED", beforeCaps["cache_diagnostics"]!!.jsonObject["reasonCode"]!!.jsonPrimitive.content)

            // 2. Persist trace -> capabilities flip immediately to AVAILABLE
            val traceId = "20261213-091500-feedface"
            TraceStore(manager).save(
                ExecutionTrace(
                    metadata = TraceMetadata(
                        traceId = traceId,
                        snapshotId = initial.configHash,
                        snapshotMatchKind = SnapshotMatchKind.LATEST_REQUEST_MATCH,
                        configHash = initial.configHash,
                        rootProject = "trace-srv",
                        recordedAt = "2026-12-13T09:15:00Z",
                        requestedTasks = listOf(":app:build"),
                        wallClockMs = 600L,
                        buildStartEpochMs = 1_000L,
                        buildEndEpochMs = 1_600L,
                        configurationCache = ConfigurationCacheOutcome.HIT,
                        succeeded = true
                    ),
                    tasks = listOf(
                        TaskExecutionSpan(":core:compileKotlin", ":core", 1_000L, 1_450L, 450L, TaskOutcome.EXECUTED),
                        TaskExecutionSpan(":app:build", ":app", 1_450L, 1_600L, 150L, TaskOutcome.EXECUTED)
                    )
                )
            )

            val afterSnap = Json.parseToJsonElement(get("/api/snapshot").body()).jsonObject
            assertEquals(1, afterSnap["traces"]!!.jsonArray.size)
            assertEquals("HIT", afterSnap["traces"]!!.jsonArray[0].jsonObject["configurationCache"]!!.jsonPrimitive.content)
            assertTrue(afterSnap["capabilities"]!!.jsonObject["execution_trace"]!!.jsonObject["available"]!!.jsonPrimitive.boolean)
            assertTrue(afterSnap["capabilities"]!!.jsonObject["cache_diagnostics"]!!.jsonObject["available"]!!.jsonPrimitive.boolean)

            val snapshotsObj = Json.parseToJsonElement(get("/api/snapshots").body()).jsonObject
            val firstMeta = snapshotsObj["snapshots"]!!.jsonArray[0].jsonObject
            assertTrue(firstMeta["capabilities"]!!.jsonObject["execution_trace"]!!.jsonObject["available"]!!.jsonPrimitive.boolean)

            // 3. /api/traces, /api/traces/{id}, /cache-doctor, /critical-path
            val listRes = get("/api/traces?snapshotId=${initial.configHash}")
            assertEquals(200, listRes.statusCode())
            assertEquals(1, Json.parseToJsonElement(listRes.body()).jsonObject["traces"]!!.jsonArray.size)

            val rawTraceRes = get("/api/traces/$traceId")
            assertEquals(200, rawTraceRes.statusCode())
            val rawTraceObj = Json.parseToJsonElement(rawTraceRes.body()).jsonObject
            assertEquals(1, rawTraceObj["traceSchemaVersion"]!!.jsonPrimitive.content.toInt())

            val cdRes = get("/api/traces/$traceId/cache-doctor")
            assertEquals(200, cdRes.statusCode())
            val cdObj = Json.parseToJsonElement(cdRes.body()).jsonObject
            assertEquals("AVAILABLE", cdObj["joinStatus"]!!.jsonPrimitive.content)
            assertEquals(":core:compileKotlin", cdObj["rootCauses"]!!.jsonArray[0].jsonObject["taskPath"]!!.jsonPrimitive.content)

            val cpRes = get("/api/traces/$traceId/critical-path")
            assertEquals(200, cpRes.statusCode())
            assertEquals(600L, Json.parseToJsonElement(cpRes.body()).jsonObject["criticalPathMs"]!!.jsonPrimitive.content.toLong())

            // 4. Security guards: 400 invalid ID, 404 missing valid ID
            assertEquals(400, get("/api/traces/short").statusCode())
            assertEquals(400, get("/api/traces/..%2Fetc%2Fpasswd").statusCode())
            assertEquals(404, get("/api/traces/20261213-000000-deadbeef").statusCode())
        } finally {
            server.stop()
        }
    }
}
