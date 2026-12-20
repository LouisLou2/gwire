package dev.gwire.server

import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.cache.SnapshotExtractor
import dev.gwire.core.model.CollectorMetadata
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.ModuleDependencyEdge
import dev.gwire.core.model.TaskGraphSnapshot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class GwireUiServerTest {
    @TempDir
    lateinit var tempDir: Path

    private fun createTestProject(extractor: SnapshotExtractor): Pair<Path, SnapshotCacheManager> {
        val projectDir = tempDir.resolve("proj")
        Files.createDirectories(projectDir.resolve("gradle/wrapper"))
        Files.writeString(projectDir.resolve("settings.gradle.kts"), "rootProject.name = \"sample\"\n")
        Files.writeString(projectDir.resolve("build.gradle.kts"), "// v1\n")
        Files.writeString(projectDir.resolve("gradle/wrapper/gradle-wrapper.properties"), "distributionUrl=gradle-9.9.2\n")
        val manager = SnapshotCacheManager(
            projectDir = projectDir,
            extractor = extractor,
            userHomeDir = tempDir.resolve("home")
        )
        return projectDir to manager
    }

    private fun sampleSnapshot(): TaskGraphSnapshot {
        return TaskGraphSnapshot(
            collector = CollectorMetadata("9.9.2", "1.0.0", emptyList()),
            rootProject = "sample",
            requestedTasks = listOf(":app:build"),
            modulePlugins = mapOf(":lib" to listOf("org.gradle.api.plugins.JavaPlugin_Decorated")),
            moduleEdges = listOf(ModuleDependencyEdge(":app", ":lib", "implementation")),
            nodes = listOf(
                GraphNode(":app:build", ":app", "org.gradle.api.DefaultTask", 0, 1),
                GraphNode(":lib:jar", ":lib", "org.gradle.api.tasks.bundling.Jar", 1, 0)
            ),
            edges = listOf(
                GraphEdge(":app:build", ":lib:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, null, true)
            )
        )
    }

    private fun httpGet(client: HttpClient, url: String, token: String? = null): HttpResponse<String> {
        val builder = HttpRequest.newBuilder(URI.create(url)).GET()
        if (token != null) builder.header("X-Gwire-Token", token)
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun httpJson(
        client: HttpClient,
        method: String,
        url: String,
        token: String,
        body: String
    ): HttpResponse<String> = client.send(
        HttpRequest.newBuilder(URI.create(url))
            .header("X-Gwire-Token", token)
            .header("Content-Type", "application/json")
            .method(method, HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofString()
    )

    @Test
    fun `serves offline UI assets, enforces token and Host security, and detects stale config`() {
        val extractor = SnapshotExtractor { _, _, _, _ -> sampleSnapshot() }
        val (projectDir, manager) = createTestProject(extractor)
        val initial = manager.snapshot(listOf(":app:build"))

        val prefsStore = UiPreferencesStore(tempDir.resolve("ui-prefs.json"))
        val server = GwireUiServer(cacheManager = manager, initialResolution = initial, prefsStore = prefsStore)
        server.start()
        try {
            val client = HttpClient.newHttpClient()
            val base = "http://127.0.0.1:${server.port}"

            // 1. UI HTML & offline check + zero CORS
            val uiRes = httpGet(client, "$base/ui/${server.token}/")
            assertEquals(200, uiRes.statusCode())
            val html = uiRes.body()
            assertFalse(html.contains("http://"))
            assertFalse(html.contains("https://"))
            assertNull(uiRes.headers().firstValue("Access-Control-Allow-Origin").orElse(null))

            // 2. Vite-emitted hashed JS & CSS offline assets + traversal guard
            val assetPaths = Regex("""/assets/[A-Za-z0-9._-]+\.(js|css)""")
                .findAll(html)
                .map { it.value }
                .distinct()
                .toList()
            assertTrue(assetPaths.any { it.endsWith(".js") }, "Expected hashed JS asset in HTML: $html")
            assertTrue(assetPaths.any { it.endsWith(".css") }, "Expected hashed CSS asset in HTML: $html")

            for (assetPath in assetPaths) {
                val assetRes = httpGet(client, "$base$assetPath")
                assertEquals(200, assetRes.statusCode())
                assertTrue(assetRes.body().isNotEmpty())
                assertNull(assetRes.headers().firstValue("Access-Control-Allow-Origin").orElse(null))
            }

            assertEquals(403, httpGet(client, "$base/assets/..%2Fsecret.txt").statusCode())

            val firstJsAsset = assetPaths.first { it.endsWith(".js") }
            Socket("127.0.0.1", server.port).use { socket ->
                val writer = OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)
                writer.write("GET $firstJsAsset HTTP/1.1\r\nHost: evil.example.com\r\nConnection: close\r\n\r\n")
                writer.flush()
                val statusLine = BufferedReader(InputStreamReader(socket.getInputStream())).readLine()
                assertTrue(statusLine.contains("403"), "Expected 403 for untrusted Host on asset, got: $statusLine")
            }

            // 3. Token enforcement (wrong UI token, missing API token, wrong API token)
            assertEquals(403, httpGet(client, "$base/ui/bad-token/").statusCode())
            assertEquals(403, httpGet(client, "$base/api/snapshot").statusCode())
            assertEquals(403, httpGet(client, "$base/api/status", "wrong").statusCode())

            // 4. DNS rebinding Host validation via raw TCP socket
            Socket("127.0.0.1", server.port).use { socket ->
                val writer = OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)
                writer.write("GET /api/snapshot?token=${server.token} HTTP/1.1\r\nHost: evil.example.com\r\nConnection: close\r\n\r\n")
                writer.flush()
                val statusLine = BufferedReader(InputStreamReader(socket.getInputStream())).readLine()
                assertTrue(statusLine.contains("403"), "Expected 403 for untrusted Host, got: $statusLine")
            }

            // 5. Valid API endpoints (/snapshot, /why, /blast-radius, /explain)
            val snapRes = httpGet(client, "$base/api/snapshot", server.token)
            assertEquals(200, snapRes.statusCode())
            assertTrue(snapRes.body().contains("\"rootProject\":\"sample\""))
            assertTrue(snapRes.body().contains("\"primaryConfigs\":[\"implementation\"]"))
            assertTrue(snapRes.body().contains("\"taskBridges\":["))
            assertTrue(snapRes.body().contains("\"taskEdgeBridges\":["))

            val whyRes = httpGet(client, "$base/api/why?task=%3Alib%3Ajar&all=false", server.token)
            assertEquals(200, whyRes.statusCode())
            assertTrue(whyRes.body().contains(":app:build"))

            val blastRes = httpGet(client, "$base/api/blast-radius?target=%3Alib%3Ajar", server.token)
            assertEquals(200, blastRes.statusCode())
            assertTrue(blastRes.body().contains("observedImpactedTasks"))

            val explainRes = httpGet(client, "$base/api/explain?task=%3Alib%3Ajar", server.token)
            assertEquals(200, explainRes.statusCode())
            assertTrue(explainRes.body().contains("Gradle Core"))

            val pathRes = httpGet(client, "$base/api/path?from=%3Aapp&to=%3Alib%3Ajar", server.token)
            assertEquals(200, pathRes.statusCode())
            assertTrue(pathRes.body().contains("\"fromKind\":\"MODULE\""))
            assertTrue(pathRes.body().contains(":app:build"))

            val prefsGetRes = httpGet(client, "$base/api/prefs", server.token)
            assertEquals(200, prefsGetRes.statusCode())
            assertTrue(prefsGetRes.body().contains("\"language\":\"en\""))

            val prefsPutRes = httpJson(
                client,
                "PUT",
                "$base/api/prefs",
                server.token,
                """{"theme":"dark","language":"zh-CN","layoutDirection":"TB","externalNodeMode":"all","hideTransitiveEdges":true,"inspectorWidth":480}"""
            )
            assertEquals(200, prefsPutRes.statusCode())
            assertTrue(prefsPutRes.body().contains("\"language\":\"zh-CN\""))
            assertEquals(UiLanguage.ZH_CN, prefsStore.load().language)

            // 6. Status endpoint detects config change
            val freshStatus = httpGet(client, "$base/api/status", server.token)
            assertEquals(200, freshStatus.statusCode())
            assertTrue(freshStatus.body().contains("\"stale\":false"))

            Files.writeString(projectDir.resolve("build.gradle.kts"), "// v2-modified\n")
            val staleStatus = httpGet(client, "$base/api/status", server.token)
            assertEquals(200, staleStatus.statusCode())
            assertTrue(staleStatus.body().contains("\"stale\":true"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun `concurrent POST api refresh enforces single-writer lock with 409 Conflict`() {
        val enteredExtract = CountDownLatch(1)
        val releaseExtract = CountDownLatch(1)
        val calls = AtomicInteger(0)

        val extractor = SnapshotExtractor { _, _, _, _ ->
            val count = calls.incrementAndGet()
            if (count == 2) {
                enteredExtract.countDown()
                releaseExtract.await(5, TimeUnit.SECONDS)
            }
            sampleSnapshot()
        }

        val (projectDir, manager) = createTestProject(extractor)
        val initial = manager.snapshot(listOf(":app:build"))
        Files.writeString(projectDir.resolve("build.gradle.kts"), "// v2-stale\n")

        val server = GwireUiServer(cacheManager = manager, initialResolution = initial)
        server.start()
        val pool = Executors.newSingleThreadExecutor()
        try {
            val client = HttpClient.newHttpClient()
            val refreshUri = URI.create("http://127.0.0.1:${server.port}/api/refresh")

            val firstFuture = pool.submit<HttpResponse<String>> {
                client.send(
                    HttpRequest.newBuilder(refreshUri)
                        .header("X-Gwire-Token", server.token)
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                    HttpResponse.BodyHandlers.ofString()
                )
            }

            assertTrue(enteredExtract.await(5, TimeUnit.SECONDS), "First refresh did not start extraction")

            val secondRes = client.send(
                HttpRequest.newBuilder(refreshUri)
                    .header("X-Gwire-Token", server.token)
                    .POST(HttpRequest.BodyPublishers.noBody())
                    .build(),
                HttpResponse.BodyHandlers.ofString()
            )
            assertEquals(409, secondRes.statusCode())

            releaseExtract.countDown()
            val firstRes = firstFuture.get(5, TimeUnit.SECONDS)
            assertEquals(200, firstRes.statusCode())

            val statusAfter = client.send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:${server.port}/api/status"))
                    .header("X-Gwire-Token", server.token)
                    .GET().build(),
                HttpResponse.BodyHandlers.ofString()
            )
            assertEquals(200, statusAfter.statusCode())
            assertTrue(statusAfter.body().contains("\"stale\":false"))
        } finally {
            releaseExtract.countDown()
            pool.shutdownNow()
            server.stop()
        }
    }

    @Test
    fun `snapshot payload exposes transitiveVia and partitioned configs for cross-module bridges`() {
        val transitiveSnap = TaskGraphSnapshot(
            collector = CollectorMetadata("9.9.2", "1.0.0", emptyList()),
            rootProject = "nia-sample",
            requestedTasks = listOf(":app:assembleDemoDebug"),
            moduleEdges = listOf(
                ModuleDependencyEdge(":app", ":core:data", "implementation"),
                ModuleDependencyEdge(":app", ":core:data", "demoDebugCompileClasspath"),
                ModuleDependencyEdge(":app", ":core:data", "prodReleaseCompileClasspath"),
                ModuleDependencyEdge(":core:data", ":core:database", "api")
            ),
            nodes = listOf(
                GraphNode(":app:assembleDemoDebug", ":app", "DefaultTask", 0, 1),
                GraphNode(":core:data:jar", ":core:data", "Jar", 0, 0),
                GraphNode(":core:database:writeAar", ":core:database", "WriteAarMetadataTask", 1, 0)
            ),
            edges = listOf(
                GraphEdge(
                    from = ":app:assembleDemoDebug",
                    to = ":core:database:writeAar",
                    type = EdgeType.ARTIFACT_BRIDGE,
                    provenance = EdgeProvenance.OBSERVED,
                    configName = null,
                    isCrossModule = true
                )
            )
        )
        val extractor = SnapshotExtractor { _, _, _, _ -> transitiveSnap }
        val (_, manager) = createTestProject(extractor)
        val initial = manager.snapshot(listOf(":app:assembleDemoDebug"))

        val server = GwireUiServer(cacheManager = manager, initialResolution = initial)
        server.start()
        try {
            val client = HttpClient.newHttpClient()
            val snapRes = client.send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:${server.port}/api/snapshot"))
                    .header("X-Gwire-Token", server.token)
                    .GET().build(),
                HttpResponse.BodyHandlers.ofString()
            )
            assertEquals(200, snapRes.statusCode())
            val body = snapRes.body()
            assertTrue(body.contains("\"activeVariant\":\"demoDebug\""))
            assertTrue(body.contains("\"isDirect\":false"))
            assertTrue(body.contains("\"transitiveVia\":[\":core:data\"]"))
            assertTrue(body.contains("\"primaryConfigs\":[\"implementation\",\"demoDebugCompileClasspath\"]"))
            assertTrue(body.contains("\"secondaryConfigs\":[\"prodReleaseCompileClasspath\"]"))
            assertTrue(body.contains("\"longestDependencyChain\""))
        } finally {
            server.stop()
        }
    }

    @Test
    fun `exposes stage 2 source-location, health, snapshots, diff, module blast, and prefs endpoints`() {
        var step = 1
        val extractor = SnapshotExtractor { _, tasks, props, _ ->
            if (step == 1) {
                sampleSnapshot()
            } else {
                TaskGraphSnapshot(
                    collector = CollectorMetadata("9.9.2", "1.1.0", props, hooksFired = false),
                    rootProject = "sample",
                    requestedTasks = tasks,
                    modulePlugins = mapOf(
                        ":app" to listOf("com.android.build.gradle.AppPlugin", "org.gradle.api.plugins.JavaPlugin_Decorated"),
                        ":lib" to listOf("org.jetbrains.kotlin.jvm")
                    ),
                    moduleEdges = listOf(ModuleDependencyEdge(":app", ":lib", "api")),
                    nodes = listOf(
                        GraphNode(":app:build", ":app", "org.gradle.api.DefaultTask", 0, 1),
                        GraphNode(":lib:jar", ":lib", "org.gradle.api.tasks.bundling.Jar", 1, 0),
                        GraphNode(":lib:extra", ":lib", "org.gradle.api.DefaultTask", 0, 0)
                    ),
                    edges = listOf(
                        GraphEdge(":app:build", ":lib:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, null, true)
                    )
                )
            }
        }
        val (projectDir, manager) = createTestProject(extractor)
        Files.createDirectories(projectDir.resolve("app"))
        Files.writeString(
            projectDir.resolve("app/build.gradle.kts"),
            "dependencies {\n  implementation(project(\":lib\"))\n}\n"
        )

        val baseline = manager.snapshot(listOf(":app:build"))
        step = 2
        Files.writeString(projectDir.resolve("build.gradle.kts"), "// v2-diff\n")
        val current = manager.snapshot(listOf(":app:build"))

        val server = GwireUiServer(cacheManager = manager, initialResolution = current)
        server.start()
        try {
            val client = HttpClient.newHttpClient()
            val base = "http://127.0.0.1:${server.port}"

            val sourceRes = httpGet(client, "$base/api/source-location?fromModule=%3Aapp&toModule=%3Alib", server.token)
            assertEquals(200, sourceRes.statusCode())
            assertTrue(sourceRes.body().contains("\"status\":\"FOUND_DIRECT\""))
            assertTrue(sourceRes.body().contains("\"lineNumber\":2"))
            assertTrue(sourceRes.body().contains("\"absoluteFilePath\""))

            val healthRes = httpGet(client, "$base/api/health", server.token)
            assertEquals(200, healthRes.statusCode())
            assertTrue(healthRes.body().contains("\"blastRadiusFootprint\""))

            val healthOptInRes = httpGet(client, "$base/api/health?includeAllScopes=true&includeLayerObservations=true", server.token)
            assertEquals(200, healthOptInRes.statusCode())
            assertTrue(healthOptInRes.body().contains("\"totalEvaluatedProjects\""))
            assertTrue(healthOptInRes.body().contains("\"pluginFootprint\""))
            assertTrue(healthOptInRes.body().contains("\"explicitDependsSummary\""))
            assertTrue(healthOptInRes.body().contains("\"moduleCycles\""))

            val snapshotsRes = httpGet(client, "$base/api/snapshots", server.token)
            assertEquals(200, snapshotsRes.statusCode())
            assertTrue(snapshotsRes.body().contains(baseline.configHash))
            assertTrue(snapshotsRes.body().contains(current.configHash))

            val diffGetRes = httpGet(client, "$base/api/diff?baseline=${baseline.configHash}", server.token)
            assertEquals(200, diffGetRes.statusCode())
            assertTrue(diffGetRes.body().contains(":lib:extra"))
            assertTrue(diffGetRes.body().contains("Extractor version mismatch"))

            val diffPostRes = httpJson(client, "POST", "$base/api/diff", server.token, """{"baseline":"${baseline.configHash}"}""")
            assertEquals(200, diffPostRes.statusCode())
            assertTrue(diffPostRes.body().contains(":lib:extra"))

            assertEquals(404, httpGet(client, "$base/api/diff?baseline=deadbeef1234", server.token).statusCode())

            val blastModRes = httpGet(client, "$base/api/blast-radius?target=%3Alib&granularity=module", server.token)
            assertEquals(200, blastModRes.statusCode())
            assertTrue(blastModRes.body().contains("\"granularity\":\"module\""))
            assertTrue(blastModRes.body().contains("\"moduleGraph\""))

            val pathRes = httpGet(client, "$base/api/path?from=%3Aapp&to=%3Alib", server.token)
            assertEquals(200, pathRes.statusCode())
            assertTrue(pathRes.body().contains("\"modulePaths\""))

            val prefsPutRes = httpJson(
                client,
                "PUT",
                "$base/api/prefs",
                server.token,
                """{"theme":"dark","fontScale":130,"sidebarCollapsed":true,"ideScheme":"vscode"}"""
            )
            assertEquals(200, prefsPutRes.statusCode())
            assertTrue(prefsPutRes.body().contains("\"fontScale\":130"))
            assertTrue(prefsPutRes.body().contains("\"sidebarCollapsed\":true"))
            assertTrue(prefsPutRes.body().contains("\"ideScheme\":\"vscode\""))

            // Snapshot switch + capabilities contract
            assertTrue(snapshotsRes.body().contains("\"capabilities\":{"))
            assertTrue(snapshotsRes.body().contains("\"static_graph\":{\"available\":true"))
            assertTrue(snapshotsRes.body().contains("\"execution_trace\":{\"available\":false,\"reasonCode\":\"NO_TRACE_RECORDED\""))
            assertTrue(snapshotsRes.body().contains("\"hooksFired\":true"))
            assertTrue(snapshotsRes.body().contains("\"hooksFired\":false"))

            val switchRes = httpJson(client, "PUT", "$base/api/snapshots/active", server.token, """{"id":"${baseline.configHash}"}""")
            assertEquals(200, switchRes.statusCode())
            assertTrue(switchRes.body().contains("\"snapshotHash\":\"${baseline.configHash}\""))
            assertFalse(switchRes.body().contains(":lib:extra"))

            val afterSwitchSnap = httpGet(client, "$base/api/snapshot", server.token)
            assertEquals(200, afterSwitchSnap.statusCode())
            assertTrue(afterSwitchSnap.body().contains("\"snapshotHash\":\"${baseline.configHash}\""))
            assertTrue(afterSwitchSnap.body().contains("\"config_avoidance\":{\"available\":false,\"reasonCode\":\"LEGACY_EXTRACTOR\""))

            assertEquals(400, httpJson(client, "PUT", "$base/api/snapshots/active", server.token, """{"id":"../bad"}""").statusCode())
            assertEquals(404, httpJson(client, "PUT", "$base/api/snapshots/active", server.token, """{"id":"deadbeef12345678"}""").statusCode())
            assertEquals(405, httpGet(client, "$base/api/snapshots/active", server.token).statusCode())
        } finally {
            server.stop()
        }
    }
}
