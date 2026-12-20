package dev.gwire.core

import dev.gwire.core.analysis.diff.GraphDiffer
import dev.gwire.core.collector.GradleDaemonClient
import dev.gwire.core.model.CURRENT_EXTRACTOR_VERSION
import dev.gwire.core.model.CURRENT_SCHEMA_VERSION
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.GraphExtractionException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class DogfoodingCollectorTest {
    private val gwireRepoRoot: Path = Path.of("").toAbsolutePath().normalize().let { cwd ->
        if (Files.exists(cwd.resolve("settings.gradle.kts"))) cwd else cwd.parent
    }

    @Test
    fun `extract gwire-cli installDist self-dogfooding graph and verify determinism`() {
        val client = GradleDaemonClient()
        val first = client.extract(
            projectDir = gwireRepoRoot,
            requestedTasks = listOf(":gwire-cli:installDist"),
            projectProperties = emptyList(),
            offline = false
        )
        val second = client.extract(
            projectDir = gwireRepoRoot,
            requestedTasks = listOf(":gwire-cli:installDist"),
            projectProperties = emptyList(),
            offline = false
        )

        assertEquals(CURRENT_SCHEMA_VERSION, first.schemaVersion)
        assertNotNull(first.generatedAt)
        assertNotNull(first.collector)
        assertEquals(CURRENT_EXTRACTOR_VERSION, first.collector?.extractorVersion)
        assertEquals("gwire", first.rootProject)

        // Verify composite build-logic was excluded (Law 3)
        assertTrue(first.nodes.none { it.path.contains("build-logic") })

        // Verify cross-module dependency between :gwire-cli and :gwire-core is captured
        assertTrue(
            first.edges.any { it.from == ":gwire-cli:compileKotlin" && it.to == ":gwire-core:jar" },
            "Expected edge :gwire-cli:compileKotlin -> :gwire-core:jar in ${first.edges.filter { it.from.startsWith(":gwire-cli:") }}"
        )
        assertTrue(first.modulePlugins[":gwire-core"].orEmpty().isNotEmpty())
        assertTrue(
            first.moduleEdges.any { it.fromModule == ":gwire-cli" && it.toModule == ":gwire-core" }
        )

        val diff = GraphDiffer.diff(first, second)
        assertTrue(diff.isEmpty, "Expected deterministic extraction, found diff: $diff")
    }

    @Test
    fun `cross-version matrix pinned 8_14_3 tooling client extracts from Gradle 8_14_3 pure-JVM gwire`() {
        val client = GradleDaemonClient(gradleVersionOverride = "8.14.3")
        val snapshot = client.extract(
            projectDir = gwireRepoRoot,
            requestedTasks = listOf(":gwire-cli:installDist"),
            projectProperties = emptyList(),
            offline = false
        )

        assertEquals("8.14.3", snapshot.collector?.gradleVersion)
        assertTrue(snapshot.nodes.none { it.path.contains("build-logic") })
        assertTrue(snapshot.edges.any { it.from == ":gwire-cli:compileKotlin" && it.to == ":gwire-core:jar" })
    }

    @Test
    fun `cross-version matrix extracts from local nowinandroid Gradle 9_9_2 if present`() {
        val niaDir = Path.of(System.getProperty("user.home"), "workspace", "projects", "nowinandroid")
        assumeTrue(Files.isDirectory(niaDir), "nowinandroid not present at $niaDir")

        val client = GradleDaemonClient()
        val snapshot = client.extract(
            projectDir = niaDir,
            requestedTasks = listOf(":app:assembleDemoDebug"),
            projectProperties = emptyList(),
            offline = false
        )

        assertEquals("nowinandroid", snapshot.rootProject)
        assertEquals("9.9.2", snapshot.collector?.gradleVersion)
        assertTrue(snapshot.nodes.size > 600)
        assertTrue(snapshot.edges.any { it.from.startsWith(":app:") })

        val transformBridges = snapshot.edges.filter { it.type == EdgeType.TRANSFORM_BRIDGE }
        assertTrue(transformBridges.isNotEmpty())
        assertTrue(
            transformBridges.none { edge ->
                val prod = edge.to.substringAfterLast(':')
                val cons = edge.from.substringAfterLast(':')
                prod.startsWith("createFullJar") &&
                    (cons.startsWith("compile") && cons.endsWith("Kotlin") || cons.startsWith("ksp"))
            },
            "createFullJar* must not bridge into compile*Kotlin or ksp* tasks"
        )
        assertTrue(
            transformBridges.none { edge ->
                val cons = edge.from.substringAfterLast(':')
                (cons.startsWith("merge") && (cons.contains("Assets") || cons.contains("Resources") || cons.contains("JniLibFolders"))) ||
                    (cons.startsWith("package") && cons.contains("Resources")) ||
                    (cons.startsWith("check") && cons.contains("AarMetadata"))
            },
            "Non-bytecode resource/asset/metadata tasks must not have TRANSFORM_BRIDGE jar dependencies"
        )
    }

    @Test
    fun `missing gradle wrapper fails fast with GraphExtractionException`(@TempDir emptyDir: Path) {
        val client = GradleDaemonClient()
        val ex = assertThrows(GraphExtractionException::class.java) {
            client.extract(
                projectDir = emptyDir,
                requestedTasks = listOf(":build"),
                projectProperties = emptyList(),
                offline = false
            )
        }
        assertTrue(ex.message!!.contains("gradle-wrapper.properties"))
    }

    @Test
    fun `candidate task filter ranks app debug builds ahead of jars and excludes test assemblies`() {
        val candidates = GradleDaemonClient.filterCandidateBuildTasks(
            listOf(
                ":app:assembleDemoDebugAndroidTest",
                ":app:assembleDemoDebugUnitTest",
                ":app:assembleProdRelease",
                ":app:assembleDemoDebug",
                ":app:assemble",
                ":core:model:jar",
                ":coil:jvmJar",
                ":build",
                ":clean"
            )
        )
        assertEquals(
            listOf(
                ":app:assembleDemoDebug",
                ":app:assembleProdRelease",
                ":app:assemble",
                ":coil:jvmJar",
                ":core:model:jar",
                ":build"
            ),
            candidates
        )
    }
}
