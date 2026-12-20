package dev.gwire.core

import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.cache.SnapshotExtractor
import dev.gwire.core.model.CollectorMetadata
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.TaskGraphSnapshot
import dev.gwire.core.trace.model.CURRENT_TRACE_SCHEMA_VERSION
import dev.gwire.core.trace.model.ConfigurationCacheOutcome
import dev.gwire.core.trace.model.DownloadSummary
import dev.gwire.core.trace.model.ExecutionTrace
import dev.gwire.core.trace.model.SnapshotMatchKind
import dev.gwire.core.trace.model.TaskExecutionSpan
import dev.gwire.core.trace.model.TaskOutcome
import dev.gwire.core.trace.model.TraceCodec
import dev.gwire.core.trace.model.TraceCorruptException
import dev.gwire.core.trace.model.TraceMetadata
import dev.gwire.core.trace.store.TraceStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class TraceStoreTest {
    @TempDir
    lateinit var tempDir: Path

    private fun sampleTrace(
        traceId: String = "20261213-090000-abcd1234",
        recordedAt: String = "2026-12-13T09:00:00Z",
        snapshotId: String? = "snap12345678",
        flags: List<String> = emptyList()
    ): ExecutionTrace = ExecutionTrace(
        traceSchemaVersion = CURRENT_TRACE_SCHEMA_VERSION,
        metadata = TraceMetadata(
            traceId = traceId,
            snapshotId = snapshotId,
            snapshotMatchKind = if (snapshotId != null) SnapshotMatchKind.LATEST_REQUEST_MATCH else SnapshotMatchKind.NONE,
            configHash = snapshotId,
            rootProject = "sample",
            recordedAt = recordedAt,
            requestedTasks = listOf(":app:assembleDebug"),
            flags = flags,
            wallClockMs = 1_200L,
            buildStartEpochMs = 1_000L,
            buildEndEpochMs = 2_200L,
            configurationCache = ConfigurationCacheOutcome.HIT,
            gradleVersion = "9.9.2",
            gitBranch = "main",
            gitShortSha = "deadbee",
            succeeded = true
        ),
        tasks = listOf(
            TaskExecutionSpan(":app:assembleDebug", ":app", 1_500L, 2_200L, 700L, TaskOutcome.EXECUTED),
            TaskExecutionSpan(":core:jar", ":core", 1_000L, 1_400L, 400L, TaskOutcome.FROM_CACHE)
        ),
        downloads = DownloadSummary(count = 2, totalBytes = 4096L, totalDurationMs = 80L, failedCount = 0)
    )

    @Test
    fun `codec validates schema versions rejects unsafe ids and masks sensitive flags`() {
        val trace = sampleTrace(
            flags = listOf(
                "-PsigningPassword=supersecret",
                "-PapiKey=xyz",
                "-DauthToken=tok123",
                "-Pandroid.useAndroidX=true"
            )
        )
        val encoded = TraceCodec.encode(trace)
        val decoded = TraceCodec.decode(encoded)
        assertEquals(listOf("-PsigningPassword=***", "-PapiKey=***", "-DauthToken=***", "-Pandroid.useAndroidX=true"), decoded.metadata.flags)
        assertEquals(":core:jar", decoded.tasks[0].taskPath) // deterministically sorted by startEpochMs

        assertThrows(TraceCorruptException::class.java) {
            TraceCodec.decode(encoded.replace("\"traceSchemaVersion\":1", "\"traceSchemaVersion\":99"))
        }

        assertFalse(TraceCodec.isSafeTraceId("../escape"))
        assertFalse(TraceCodec.isSafeTraceId("a/b"))
        assertFalse(TraceCodec.isSafeTraceId("short"))
        assertTrue(TraceCodec.isSafeTraceId("20261213-090000-abcd1234"))
        assertTrue(TraceCodec.isSafeTraceId(TraceCodec.generateTraceId()))

        val missTrace = sampleTrace(traceId = "20261213-090100-11223344").let { t ->
            t.copy(metadata = t.metadata.copy(configurationCache = ConfigurationCacheOutcome.MISS))
        }
        val disabledTrace = sampleTrace(traceId = "20261213-090200-11223344").let { t ->
            t.copy(metadata = t.metadata.copy(configurationCache = ConfigurationCacheOutcome.DISABLED))
        }
        assertEquals(ConfigurationCacheOutcome.MISS, TraceCodec.decode(TraceCodec.encode(missTrace)).metadata.configurationCache)
        assertEquals(ConfigurationCacheOutcome.DISABLED, TraceCodec.decode(TraceCodec.encode(disabledTrace)).metadata.configurationCache)
    }

    @Test
    fun `trace store persists separately from snapshots self-heals index and evicts lru beyond 20`() {
        val projectDir = tempDir.resolve("proj")
        Files.createDirectories(projectDir.resolve("gradle/wrapper"))
        Files.writeString(projectDir.resolve("settings.gradle.kts"), "rootProject.name = \"sample\"\n")
        Files.writeString(projectDir.resolve("gradle/wrapper/gradle-wrapper.properties"), "distributionUrl=gradle-9.9.2\n")

        val fakeExtractor = SnapshotExtractor { _, tasks, _, _ ->
            TaskGraphSnapshot(
                schemaVersion = 1,
                collector = CollectorMetadata("9.9.2", "2.0.0", emptyList(), hooksFired = true),
                rootProject = "sample",
                requestedTasks = tasks,
                modulePlugins = emptyMap(),
                moduleEdges = emptyList(),
                nodes = listOf(GraphNode(tasks.first(), ":app", "DefaultTask", 0, 0)),
                edges = emptyList()
            )
        }
        val cacheMgr = SnapshotCacheManager(projectDir = projectDir, extractor = fakeExtractor)
        val cached = cacheMgr.snapshot(listOf(":app:assembleDebug"))
        val snapshotBytesBefore = Files.readString(cached.cacheFile)

        val store = TraceStore(cacheMgr)
        for (i in 1..22) {
            val sec = i.toString().padStart(2, '0')
            store.save(
                sampleTrace(
                    traceId = "20261213-0900$sec-deadbeef",
                    recordedAt = "2026-12-13T09:00:${sec}Z",
                    snapshotId = cached.configHash
                )
            )
        }

        assertEquals(snapshotBytesBefore, Files.readString(cached.cacheFile))
        val listed = store.list()
        assertEquals(20, listed.size)
        assertEquals("20261213-090022-deadbeef", listed.first().traceId)
        assertEquals("20261213-090022-deadbeef", store.latest(cached.configHash)?.metadata?.traceId)
        assertNull(store.load("20261213-090001-deadbeef"))
        assertNull(store.load("20261213-090002-deadbeef"))
        assertNull(store.load("../../etc/passwd"))

        // Self-healing index when index.json is deleted
        Files.deleteIfExists(store.tracesDir.resolve("index.json"))
        val rebuilt = store.list(snapshotId = cached.configHash)
        assertEquals(20, rebuilt.size)
        assertTrue(Files.isRegularFile(store.tracesDir.resolve("index.json")))
    }

    @Test
    fun `resolveSnapshotAssociation detects explicit latest match and none`() {
        val projectDir = tempDir.resolve("assoc")
        Files.createDirectories(projectDir.resolve("gradle/wrapper"))
        Files.writeString(projectDir.resolve("settings.gradle.kts"), "rootProject.name = \"assoc\"\n")
        Files.writeString(projectDir.resolve("gradle/wrapper/gradle-wrapper.properties"), "distributionUrl=gradle-9.9.2\n")

        val fakeExtractor = SnapshotExtractor { _, tasks, _, _ ->
            TaskGraphSnapshot(
                schemaVersion = 1,
                collector = CollectorMetadata("9.9.2", "2.0.0", emptyList(), hooksFired = true),
                rootProject = "assoc",
                requestedTasks = tasks,
                modulePlugins = emptyMap(),
                moduleEdges = emptyList(),
                nodes = listOf(GraphNode(tasks.first(), ":app", "DefaultTask", 0, 0)),
                edges = emptyList()
            )
        }
        val cacheMgr = SnapshotCacheManager(projectDir = projectDir, extractor = fakeExtractor)

        val none = TraceStore.resolveSnapshotAssociation(cacheMgr, listOf(":app:assembleDebug"))
        assertEquals(SnapshotMatchKind.NONE, none.matchKind)
        assertNull(none.snapshotId)

        val snap = cacheMgr.snapshot(listOf(":app:assembleDebug"))
        val auto = TraceStore.resolveSnapshotAssociation(cacheMgr, listOf(":app:assembleDebug"))
        assertEquals(SnapshotMatchKind.LATEST_REQUEST_MATCH, auto.matchKind)
        assertEquals(snap.configHash, auto.snapshotId)

        val explicit = TraceStore.resolveSnapshotAssociation(cacheMgr, listOf(":app:assembleDebug"), explicitSnapshotId = snap.configHash)
        assertEquals(SnapshotMatchKind.EXPLICIT, explicit.matchKind)
        assertNotNull(explicit.snapshotId)
    }
}
