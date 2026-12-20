package dev.gwire.core

import dev.gwire.core.analysis.diff.GraphDiffer
import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.cache.SnapshotExtractor
import dev.gwire.core.model.CollectorMetadata
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.SnapshotCodec
import dev.gwire.core.model.SnapshotNotFoundException
import dev.gwire.core.model.TaskGraphSnapshot
import dev.gwire.core.model.UnsupportedSchemaException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class SnapshotCacheManagerTest {
    @TempDir
    lateinit var tempDir: Path

    private fun createSampleProject(root: Path): Path {
        val projectDir = root.resolve("sample-project")
        Files.createDirectories(projectDir.resolve("src/main/kotlin"))
        Files.createDirectories(projectDir.resolve("gradle/wrapper"))
        Files.createDirectories(projectDir.resolve("build-logic/src/main/kotlin"))
        Files.createDirectories(projectDir.resolve("buildSrc/src/main/kotlin"))

        Files.writeString(projectDir.resolve("settings.gradle.kts"), "rootProject.name = \"sample\"\n")
        Files.writeString(projectDir.resolve("build.gradle.kts"), "plugins { kotlin(\"jvm\") }\n")
        Files.writeString(projectDir.resolve("gradle.properties"), "org.gradle.jvmargs=-Xmx2g\n")
        Files.writeString(projectDir.resolve("gradle/libs.versions.toml"), "[versions]\nkotlin = \"2.4.21\"\n")
        Files.writeString(projectDir.resolve("gradle/wrapper/gradle-wrapper.properties"), "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.9.2-bin.zip\n")
        Files.writeString(projectDir.resolve("src/main/kotlin/App.kt"), "fun main() = println(\"v1\")\n")
        Files.writeString(projectDir.resolve("build-logic/build.gradle.kts"), "plugins { `kotlin-dsl` }\n")
        Files.writeString(projectDir.resolve("build-logic/src/main/kotlin/conv.gradle.kts"), "// v1\n")
        Files.writeString(projectDir.resolve("buildSrc/build.gradle.kts"), "plugins { `kotlin-dsl` }\n")
        Files.writeString(projectDir.resolve("buildSrc/src/main/kotlin/Helper.kt"), "object Helper { const val V = 1 }\n")
        return projectDir
    }

    private fun sampleSnapshot(requestedTasks: List<String>, flags: List<String> = emptyList()): TaskGraphSnapshot {
        return TaskGraphSnapshot(
            generatedAt = "2026-11-29T00:00:00Z",
            collector = CollectorMetadata("9.9.2", "1.0.0", flags),
            rootProject = "sample",
            requestedTasks = requestedTasks,
            nodes = listOf(
                GraphNode(":app:build", ":app", "DefaultTask", inDegree = 0, outDegree = 1),
                GraphNode(":lib:jar", ":lib", "Jar", inDegree = 1, outDegree = 0)
            ),
            edges = listOf(
                GraphEdge(":app:build", ":lib:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, null, true)
            )
        )
    }

    @Test
    fun `modifying src main kotlin file produces exact same hash`() {
        val projectDir = createSampleProject(tempDir)
        val homeDir = tempDir.resolve("home")
        val manager = SnapshotCacheManager(projectDir = projectDir, userHomeDir = homeDir)

        val hashBefore = manager.computeConfigHash(listOf(":app:build"))
        Files.writeString(projectDir.resolve("src/main/kotlin/App.kt"), "fun main() = println(\"v2-edited-code\")\n")
        Files.writeString(projectDir.resolve("src/main/kotlin/NewClass.kt"), "class NewClass\n")
        val hashAfter = manager.computeConfigHash(listOf(":app:build"))

        assertEquals(hashBefore, hashAfter)
    }

    @Test
    fun `modifying build-logic or buildSrc produces different hash`() {
        val projectDir = createSampleProject(tempDir)
        val homeDir = tempDir.resolve("home")
        val manager = SnapshotCacheManager(projectDir = projectDir, userHomeDir = homeDir)

        val baseline = manager.computeConfigHash(listOf(":app:build"))

        Files.writeString(projectDir.resolve("build-logic/src/main/kotlin/conv.gradle.kts"), "// v2\n")
        val afterBuildLogic = manager.computeConfigHash(listOf(":app:build"))
        assertNotEquals(baseline, afterBuildLogic)

        Files.writeString(projectDir.resolve("buildSrc/src/main/kotlin/Helper.kt"), "object Helper { const val V = 2 }\n")
        val afterBuildSrc = manager.computeConfigHash(listOf(":app:build"))
        assertNotEquals(afterBuildLogic, afterBuildSrc)
    }

    @Test
    fun `modifying build gradle kts, libs versions toml, extractor version, or -P args changes hash`() {
        val projectDir = createSampleProject(tempDir)
        val homeDir = tempDir.resolve("home")
        val managerV1 = SnapshotCacheManager(projectDir = projectDir, extractorVersion = "1.0.0", userHomeDir = homeDir)

        val baseline = managerV1.computeConfigHash(listOf(":app:build"), listOf("-Penv=dev"))

        val withDifferentProp = managerV1.computeConfigHash(listOf(":app:build"), listOf("-Penv=prod"))
        assertNotEquals(baseline, withDifferentProp)

        val managerV2 = SnapshotCacheManager(projectDir = projectDir, extractorVersion = "1.0.1", userHomeDir = homeDir)
        assertNotEquals(baseline, managerV2.computeConfigHash(listOf(":app:build"), listOf("-Penv=dev")))

        Files.writeString(projectDir.resolve("build.gradle.kts"), "plugins { kotlin(\"jvm\") }\ndependencies {}\n")
        val afterBuildGradle = managerV1.computeConfigHash(listOf(":app:build"), listOf("-Penv=dev"))
        assertNotEquals(baseline, afterBuildGradle)

        Files.writeString(projectDir.resolve("gradle/libs.versions.toml"), "[versions]\nkotlin = \"2.1.21\"\n")
        val afterToml = managerV1.computeConfigHash(listOf(":app:build"), listOf("-Penv=dev"))
        assertNotEquals(afterBuildGradle, afterToml)
    }

    @Test
    fun `two consecutive extractions on unchanged inputs are structurally identical`() {
        val projectDir = createSampleProject(tempDir)
        val homeDir = tempDir.resolve("home")
        var extractionCount = 0
        val extractor = SnapshotExtractor { _, tasks, props, _ ->
            extractionCount++
            // Simulate non-deterministic timestamps and shuffled order across extractions
            TaskGraphSnapshot(
                generatedAt = "2026-11-29T00:00:0${extractionCount}Z",
                collector = CollectorMetadata("9.9.2", "1.0.0", props),
                rootProject = "sample",
                requestedTasks = tasks,
                nodes = listOf(
                    GraphNode(":lib:jar", ":lib", "Jar", 1, 0),
                    GraphNode(":app:build", ":app", "DefaultTask", 0, 1)
                ).let { if (extractionCount == 1) it else it.reversed() },
                edges = listOf(
                    GraphEdge(":app:build", ":lib:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, null, true)
                )
            )
        }

        val manager = SnapshotCacheManager(projectDir = projectDir, extractor = extractor, userHomeDir = homeDir)
        val first = manager.snapshot(listOf(":app:build"), refresh = true)
        val second = manager.snapshot(listOf(":app:build"), refresh = true)

        assertEquals(2, extractionCount)
        assertEquals(first.configHash, second.configHash)
        val diff = GraphDiffer.diff(first.snapshot, second.snapshot)
        assertTrue(diff.isEmpty)
    }

    @Test
    fun `loading json with schemaVersion 99 throws UnsupportedSchemaException`() {
        val projectDir = createSampleProject(tempDir)
        val homeDir = tempDir.resolve("home")
        val manager = SnapshotCacheManager(projectDir = projectDir, userHomeDir = homeDir)

        val badFile = projectDir.resolve("bad-schema.json")
        Files.writeString(
            badFile,
            """{"schemaVersion": 99, "rootProject": "sample", "requestedTasks": [":app:build"], "nodes": [], "edges": []}"""
        )

        val ex = assertThrows(UnsupportedSchemaException::class.java) {
            manager.readAndValidate(badFile)
        }
        assertEquals(99, ex.foundVersion)
        assertTrue(ex.message!!.contains("Run 'gwire snapshot <root> --refresh'"))
    }

    @Test
    fun `cold start without cache or --for fails fast and warm config change auto-refreshes`() {
        val projectDir = createSampleProject(tempDir)
        val homeDir = tempDir.resolve("home")
        var extractions = 0
        val extractor = SnapshotExtractor { _, tasks, props, _ ->
            extractions++
            sampleSnapshot(tasks, props)
        }
        val manager = SnapshotCacheManager(projectDir = projectDir, extractor = extractor, userHomeDir = homeDir)

        assertThrows(SnapshotNotFoundException::class.java) {
            manager.resolveForQuery(forRootTask = null)
        }

        val initial = manager.snapshot(listOf(":app:build"))
        assertFalse(initial.cacheHit)
        assertEquals(1, extractions)

        val warmHit = manager.resolveForQuery(forRootTask = null)
        assertTrue(warmHit.cacheHit)
        assertEquals(1, extractions)

        // Modifying build.gradle.kts triggers automatic re-extraction for known root
        Files.writeString(projectDir.resolve("build.gradle.kts"), "plugins { kotlin(\"jvm\") }\n// changed\n")
        val warmRefresh = manager.resolveForQuery(forRootTask = null)
        assertFalse(warmRefresh.cacheHit)
        assertEquals(2, extractions)
        assertEquals(listOf(":app:build"), warmRefresh.snapshot.requestedTasks)
    }

    @Test
    fun `lists cached snapshots and guards loadCachedSnapshotById against path traversal`() {
        val projectDir = createSampleProject(tempDir)
        val homeDir = tempDir.resolve("home")
        val manager = SnapshotCacheManager(
            projectDir = projectDir,
            extractor = SnapshotExtractor { _, tasks, props, _ -> sampleSnapshot(tasks, props) },
            userHomeDir = homeDir
        )

        val first = manager.snapshot(listOf(":app:build"))
        Files.writeString(projectDir.resolve("build.gradle.kts"), "plugins { kotlin(\"jvm\") }\n// v2\n")
        val second = manager.snapshot(listOf(":app:build"))

        val listed = manager.listCachedSnapshots(activeHash = second.configHash)
        assertEquals(2, listed.size)
        assertTrue(listed.any { it.id == second.configHash && it.isActive })
        assertTrue(listed.any { it.id == first.configHash && !it.isActive })

        assertTrue(manager.loadCachedSnapshotById(first.configHash) != null)
        assertTrue(manager.loadCachedSnapshotById("../etc/passwd") == null)
        assertTrue(manager.loadCachedSnapshotById("short") == null)
    }
}
