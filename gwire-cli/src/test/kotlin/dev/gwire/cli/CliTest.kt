package dev.gwire.cli

import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.testing.test
import dev.gwire.cli.commands.ops.DiffCommand
import dev.gwire.cli.commands.ops.SnapshotCommand
import dev.gwire.cli.commands.ops.ViewCommand
import dev.gwire.cli.commands.query.BlastRadiusCommand
import dev.gwire.cli.commands.query.ExplainCommand
import dev.gwire.cli.commands.query.HealthCommand
import dev.gwire.cli.commands.query.HotspotsCommand
import dev.gwire.cli.commands.query.ModulesCommand
import dev.gwire.cli.commands.query.PathCommand
import dev.gwire.cli.commands.query.WhyCommand
import dev.gwire.core.model.CollectorMetadata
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

class CliTest {
    @TempDir
    lateinit var tempDir: Path

    private data class RunOutput(val statusCode: Int, val stdout: String, val stderr: String)

    private fun runCli(args: String): RunOutput {
        val origOut = System.out
        val origErr = System.err
        val outBuf = ByteArrayOutputStream()
        val errBuf = ByteArrayOutputStream()
        try {
            System.setOut(PrintStream(outBuf, true, Charsets.UTF_8))
            System.setErr(PrintStream(errBuf, true, Charsets.UTF_8))
            val cmd = WireCommand().subcommands(
                VersionCommand(),
                SnapshotCommand(),
                WhyCommand(),
                PathCommand(),
                DiffCommand(),
                ExplainCommand(),
                ModulesCommand(),
                HotspotsCommand(),
                BlastRadiusCommand(),
                HealthCommand(),
                ViewCommand()
            )
            val result = cmd.test(args)
            return RunOutput(
                statusCode = result.statusCode,
                stdout = outBuf.toString(Charsets.UTF_8) + result.stdout,
                stderr = errBuf.toString(Charsets.UTF_8) + result.stderr
            )
        } finally {
            System.setOut(origOut)
            System.setErr(origErr)
        }
    }

    private fun writeSampleSnapshot(file: Path, collector: CollectorMetadata? = null): Path {
        val snap = TaskGraphSnapshot(
            collector = collector,
            rootProject = "sample",
            requestedTasks = listOf(":app:build"),
            modulePlugins = mapOf(":lib" to listOf("org.jetbrains.kotlin.jvm")),
            moduleEdges = listOf(ModuleDependencyEdge(":app", ":lib", "implementation")),
            nodes = listOf(
                GraphNode(":app:build", ":app", "DefaultTask", 0, 1),
                GraphNode(":lib:jar", ":lib", "Jar", 1, 0)
            ),
            edges = listOf(
                GraphEdge(":app:build", ":lib:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, null, true)
            )
        )
        Files.writeString(file, SnapshotCodec.encode(snap), Charsets.UTF_8)
        return file
    }

    @Test
    fun `cold start without cache fails fast with actionable message`() {
        val result = runCli("why :app:build --project $tempDir")
        assertNotEquals(0, result.statusCode)
        assertTrue(result.stderr.contains("No cached snapshot found for this project."))
        assertTrue(result.stderr.contains("gwire snapshot :app:assembleDebug"))
        assertTrue(result.stderr.contains("gwire snapshot"))
    }

    @Test
    fun `why and explain print provenance tags and module attribution`() {
        val snapFile = writeSampleSnapshot(tempDir.resolve("snap.json"))

        val whyResult = runCli("why :lib:jar --snapshot $snapFile")
        assertEquals(0, whyResult.statusCode)
        assertTrue(whyResult.stdout.contains("[OBSERVED]"))
        assertTrue(whyResult.stdout.contains("module-configs=implementation"))

        val explainResult = runCli("explain :lib:jar --snapshot $snapFile")
        assertEquals(0, explainResult.statusCode)
        assertTrue(explainResult.stdout.contains("[OBSERVED]"))
        assertTrue(explainResult.stdout.contains("org.jetbrains.kotlin.jvm"))
        assertTrue(explainResult.stdout.contains("Owner:"))
    }

    @Test
    fun `modules, hotspots, blast-radius, and machine exports render accurately`() {
        val snap = TaskGraphSnapshot(
            collector = CollectorMetadata("9.9.2", "1.0.0", emptyList()),
            rootProject = "sample",
            requestedTasks = listOf(":app:build"),
            modulePlugins = mapOf(
                ":app" to listOf("org.jetbrains.kotlin.gradle.plugin.KotlinPluginWrapper"),
                ":lib" to listOf("org.gradle.api.plugins.JavaPlugin_Decorated")
            ),
            moduleEdges = listOf(ModuleDependencyEdge(":app", ":lib", "implementation")),
            nodes = listOf(
                GraphNode(":app:build", ":app", "org.gradle.api.DefaultTask", 0, 1),
                GraphNode(":app:compileKotlin", ":app", "org.jetbrains.kotlin.gradle.tasks.KotlinCompile", 1, 1),
                GraphNode(":lib:jar", ":lib", "org.gradle.api.tasks.bundling.Jar", 1, 0)
            ),
            edges = listOf(
                GraphEdge(":app:build", ":app:compileKotlin", EdgeType.EXPLICIT_DEPENDS, EdgeProvenance.OBSERVED, null, false),
                GraphEdge(":app:compileKotlin", ":lib:jar", EdgeType.TRANSFORM_BRIDGE, EdgeProvenance.INFERRED, "compileClasspath", true)
            )
        )
        val snapFile = tempDir.resolve("macro.json")
        Files.writeString(snapFile, SnapshotCodec.encode(snap), Charsets.UTF_8)

        val modulesText = runCli("modules --snapshot $snapFile")
        assertEquals(0, modulesText.statusCode)
        assertTrue(modulesText.stdout.contains(":app -> :lib"))
        assertTrue(modulesText.stdout.contains("[INFERRED]"))

        val modulesJson = runCli("modules --snapshot $snapFile --json")
        assertEquals(0, modulesJson.statusCode)
        assertTrue(modulesJson.stdout.contains("\"totalModules\": 2"))

        val hotspotsText = runCli("hotspots --snapshot $snapFile --top 3")
        assertEquals(0, hotspotsText.statusCode)
        assertTrue(hotspotsText.stdout.contains("Coupling Hubs"))
        assertFalse(hotspotsText.stdout.lowercase().contains("bottleneck"))
        assertTrue(hotspotsText.stdout.contains("Longest Dependency Chain (2 hops)"))

        val hotspotsJson = runCli("hotspots --snapshot $snapFile --json")
        assertEquals(0, hotspotsJson.statusCode)
        assertTrue(hotspotsJson.stdout.contains("\"couplingHubs\""))

        val blastTask = runCli("blast-radius :lib:jar --snapshot $snapFile")
        assertEquals(0, blastTask.statusCode)
        assertTrue(blastTask.stdout.contains("Affected Root Tasks (1)"))
        assertTrue(blastTask.stdout.contains(":app:build"))
        assertTrue(blastTask.stdout.contains("[INFERRED]"))

        val blastModuleDot = runCli("blast-radius :lib --snapshot $snapFile --dot")
        assertEquals(0, blastModuleDot.statusCode)
        assertTrue(blastModuleDot.stdout.contains("digraph gwire_blast_radius"))
        assertTrue(blastModuleDot.stdout.contains("[INFERRED] TRANSFORM_BRIDGE"))

        val blastJson = runCli("blast-radius :lib:jar --snapshot $snapFile --json")
        assertEquals(0, blastJson.statusCode)
        assertTrue(blastJson.stdout.contains("\"targetKind\": \"TASK\""))

        val whyJson = runCli("why :lib:jar --snapshot $snapFile --json")
        assertEquals(0, whyJson.statusCode)
        assertTrue(whyJson.stdout.contains("\"targetTask\": \":lib:jar\""))

        val whyDot = runCli("why :lib:jar --snapshot $snapFile --dot")
        assertEquals(0, whyDot.statusCode)
        assertTrue(whyDot.stdout.contains("digraph gwire_why"))

        val explainJson = runCli("explain :app:compileKotlin --snapshot $snapFile --json")
        assertEquals(0, explainJson.statusCode)
        assertTrue(explainJson.stdout.contains("\"owner\": \"KGP\""))

        val diffJson = runCli("diff $snapFile --snapshot $snapFile --json")
        assertEquals(0, diffJson.statusCode)
        assertTrue(diffJson.stdout.contains("\"addedNodes\": []"))
    }

    @Test
    fun `diff warns on null or mismatched collector metadata`() {
        val base = writeSampleSnapshot(tempDir.resolve("base.json"), collector = null)
        val curr = writeSampleSnapshot(tempDir.resolve("curr.json"), collector = CollectorMetadata("9.9.2", "1.0.0", emptyList()))

        val diffResult = runCli("diff $base --snapshot $curr")
        assertEquals(0, diffResult.statusCode)
        assertTrue(diffResult.stdout.contains("WARNING"))
        assertTrue(diffResult.stdout.contains("unknown collector provenance"))
    }

    @Test
    fun `view prints task list when fzf is unavailable or succeeds`() {
        val snapFile = writeSampleSnapshot(tempDir.resolve("view.json"))
        val viewResult = runCli("view --snapshot $snapFile")
        assertEquals(0, viewResult.statusCode)
        assertTrue(viewResult.stdout.contains(":app:build"))
        assertTrue(viewResult.stdout.contains(":lib:jar"))
    }

    @Test
    fun `path, health, explain source locator, and blast granularity module work end-to-end`() {
        val projDir = tempDir.resolve("proj")
        Files.createDirectories(projDir.resolve("app"))
        Files.writeString(
            projDir.resolve("app/build.gradle.kts"),
            "dependencies {\n  implementation(project(\":lib\"))\n}\n"
        )

        val snap = TaskGraphSnapshot(
            collector = CollectorMetadata("9.9.2", "1.0.0", emptyList()),
            rootProject = "sample",
            requestedTasks = listOf(":app:assembleDemoDebug"),
            modulePlugins = mapOf(
                ":app" to listOf("org.gradle.api.plugins.JavaPlugin_Decorated", "com.android.build.gradle.AppPlugin"),
                ":lib" to listOf("org.jetbrains.kotlin.jvm")
            ),
            moduleEdges = listOf(
                ModuleDependencyEdge(":app", ":lib", "implementation"),
                ModuleDependencyEdge(":app", ":lib", "demoDebugCompileClasspath"),
                ModuleDependencyEdge(":app", ":lib", "prodReleaseCompileClasspath")
            ),
            nodes = listOf(
                GraphNode(":app:assembleDemoDebug", ":app", "org.gradle.api.DefaultTask", 0, 1),
                GraphNode(":lib:jar", ":lib", "org.gradle.api.tasks.bundling.Jar", 1, 0)
            ),
            edges = listOf(
                GraphEdge(":app:assembleDemoDebug", ":lib:jar", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, null, true)
            )
        )
        val snapFile = tempDir.resolve("stage2.json")
        Files.writeString(snapFile, SnapshotCodec.encode(snap), Charsets.UTF_8)

        val pathText = runCli("path :app :lib --snapshot $snapFile")
        assertEquals(0, pathText.statusCode)
        assertTrue(pathText.stdout.contains("[modules: :app -> :lib]"))
        assertTrue(pathText.stdout.contains("(+1 more)"))

        val pathAllConfigs = runCli("path :app :lib --snapshot $snapFile --all-configs")
        assertEquals(0, pathAllConfigs.statusCode)
        assertTrue(pathAllConfigs.stdout.contains("prodReleaseCompileClasspath"))

        val healthJson = runCli("health --snapshot $snapFile --json")
        assertEquals(0, healthJson.statusCode)
        assertTrue(healthJson.stdout.contains("\"blastRadiusFootprint\""))

        val explainText = runCli("explain :app:assembleDemoDebug --snapshot $snapFile --project $projDir")
        assertEquals(0, explainText.statusCode)
        assertTrue(explainText.stdout.contains("Gradle built-in plugins hidden"))
        assertTrue(explainText.stdout.contains("app/build.gradle.kts:2"))

        val blastMod = runCli("blast-radius :lib --snapshot $snapFile --granularity module")
        assertEquals(0, blastMod.statusCode)
        assertTrue(blastMod.stdout.contains("Module Impact Summary"))
    }

    @Test
    fun `snapshot without task discovers candidates and supports interactive and non-interactive pick`() {
        val nonInteractive = SnapshotCommand(
            candidateTaskProvider = { _, _ -> listOf(":app:assembleDemoDebug", ":core:model:jar") },
            promptLine = { null }
        )
        val nonInteractiveResult = nonInteractive.test(listOf("-p", tempDir.toString()))
        assertNotEquals(0, nonInteractiveResult.statusCode)

        var extractedRoots: List<String> = emptyList()
        val sampleSnap = TaskGraphSnapshot(
            rootProject = "sample",
            requestedTasks = listOf(":app:assembleDemoDebug"),
            nodes = listOf(GraphNode(":app:assembleDemoDebug", ":app", "DefaultTask", 0, 0)),
            edges = emptyList()
        )
        val interactive = SnapshotCommand(
            candidateTaskProvider = { _, _ -> listOf(":app:assembleDemoDebug", ":core:model:jar") },
            promptLine = { "1" },
            cacheManagerFactory = { dir ->
                dev.gwire.core.cache.SnapshotCacheManager(
                    projectDir = dir,
                    extractor = dev.gwire.core.cache.SnapshotExtractor { _, tasks, _, _ ->
                        extractedRoots = tasks
                        sampleSnap.copy(requestedTasks = tasks)
                    }
                )
            }
        )
        val interactiveResult = interactive.test(listOf("-p", tempDir.toString()))
        assertEquals(0, interactiveResult.statusCode)
        assertEquals(listOf(":app:assembleDemoDebug"), extractedRoots)
    }
}
