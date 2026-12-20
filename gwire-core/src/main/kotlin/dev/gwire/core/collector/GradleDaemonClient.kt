package dev.gwire.core.collector

import dev.gwire.core.analysis.rules.DependencyScopeClassifier
import dev.gwire.core.cache.GitMetadataReader
import dev.gwire.core.cache.SnapshotExtractor
import dev.gwire.core.model.CURRENT_EXTRACTOR_VERSION
import dev.gwire.core.model.GraphExtractionException
import dev.gwire.core.model.SnapshotCodec
import dev.gwire.core.model.TaskGraphSnapshot
import org.gradle.tooling.GradleConnector
import org.gradle.tooling.model.GradleProject
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64

/**
 * Gradle Tooling API client (`gradle-tooling-api:8.14.3` pinned) that extracts static
 * task & module wiring snapshots using `--dry-run` and the embedded init script.
 */
class GradleDaemonClient(
    private val gradleVersionOverride: String? = null,
    private val extractorVersion: String = CURRENT_EXTRACTOR_VERSION
) : SnapshotExtractor {

    override fun extract(
        projectDir: Path,
        requestedTasks: List<String>,
        projectProperties: List<String>,
        offline: Boolean
    ): TaskGraphSnapshot {
        require(requestedTasks.isNotEmpty()) { "At least one requested task is required." }

        val normalizedDir = projectDir.toAbsolutePath().normalize()
        val wrapperProps = normalizedDir.resolve("gradle/wrapper/gradle-wrapper.properties")
        if (!Files.isRegularFile(wrapperProps)) {
            throw GraphExtractionException(
                "Missing gradle/wrapper/gradle-wrapper.properties in $normalizedDir. " +
                    "Ensure this is a Gradle Wrapper project before running gwire."
            )
        }

        val initScriptBytes = loadInitScriptBytes()
        val tempInitScript = Files.createTempFile("gwire-extractor-", ".init.gradle.kts")
        val tempOutputJson = Files.createTempFile("gwire-snapshot-", ".json")
        val stderrBuffer = ByteArrayOutputStream()

        try {
            Files.write(tempInitScript, initScriptBytes)

            val normalizedProps = normalizeProjectProperties(projectProperties)
            val encodedFlags = normalizedProps.joinToString(",") { prop ->
                Base64.getEncoder().encodeToString(prop.toByteArray(Charsets.UTF_8))
            }

            val arguments = ArrayList<String>(12 + normalizedProps.size)
            arguments.add("--init-script")
            arguments.add(tempInitScript.toAbsolutePath().toString())
            arguments.add("--dry-run")
            arguments.add("--no-configuration-cache")
            // NOTE: Law 2 — Pairwise Isolated Projects override: Gradle 9.x renamed the IP flag
            // from org.gradle.unsafe.isolated-projects to org.gradle.isolated-projects; both must be disabled.
            arguments.add("-Dorg.gradle.unsafe.isolated-projects=false")
            arguments.add("-Dorg.gradle.isolated-projects=false")
            val javaPaths = listOfNotNull(
                System.getProperty("java.home"),
                System.getenv("JAVA_HOME")
            ).distinct().joinToString(",")
            if (javaPaths.isNotEmpty()) {
                arguments.add("-Dorg.gradle.java.installations.paths=$javaPaths")
            }
            arguments.add("-Dgwire.output=${tempOutputJson.toAbsolutePath()}")
            arguments.add("-Dgwire.extractorVersion=$extractorVersion")
            if (encodedFlags.isNotEmpty()) {
                arguments.add("-Dgwire.flags=$encodedFlags")
            }
            if (offline) {
                arguments.add("--offline")
            }
            for (prop in normalizedProps) {
                arguments.add(prop)
            }

            val connector = GradleConnector.newConnector()
                .forProjectDirectory(normalizedDir.toFile())
            if (gradleVersionOverride != null) {
                connector.useGradleVersion(gradleVersionOverride)
            }

            connector.connect().use { connection ->
                connection.newBuild()
                    .forTasks(*requestedTasks.toTypedArray())
                    .withArguments(arguments)
                    .setStandardError(stderrBuffer)
                    .run()
            }

            if (!Files.isRegularFile(tempOutputJson) || Files.size(tempOutputJson) == 0L) {
                val stderrText = stderrBuffer.toString(Charsets.UTF_8).trim()
                throw GraphExtractionException(
                    "Gradle dry-run finished without producing snapshot output for tasks $requestedTasks." +
                        if (stderrText.isNotEmpty()) "\nStderr:\n$stderrText" else ""
                )
            }

            val jsonText = Files.readString(tempOutputJson, Charsets.UTF_8)
            val decoded = SnapshotCodec.decode(jsonText)
            val collector = decoded.collector
            if (collector == null || !collector.hooksFired || decoded.nodes.isEmpty()) {
                throw GraphExtractionException(
                    "Gradle init-script hooks did not produce a valid task graph for $requestedTasks " +
                        "(hooksFired=${collector?.hooksFired}, nodes=${decoded.nodes.size})."
                )
            }
            val gitInfo = GitMetadataReader.read(normalizedDir)
            val classifiedEdges = decoded.moduleEdges.map { me ->
                me.copy(scope = DependencyScopeClassifier.classify(me.configName))
            }
            val enriched = decoded.copy(
                collector = collector.copy(
                    gitBranch = gitInfo.branch,
                    gitShortSha = gitInfo.shortSha
                ),
                moduleEdges = classifiedEdges
            )
            return SnapshotCodec.normalize(enriched)
        } catch (ex: GraphExtractionException) {
            throw ex
        } catch (ex: Exception) {
            val stderrText = stderrBuffer.toString(Charsets.UTF_8).trim()
            val detail = if (stderrText.isNotEmpty()) "\nGradle stderr:\n$stderrText" else ""
            throw GraphExtractionException(
                "Failed to extract Gradle task graph for $requestedTasks in $normalizedDir: ${ex.message}$detail",
                ex
            )
        } finally {
            runCatching { Files.deleteIfExists(tempInitScript) }
            runCatching { Files.deleteIfExists(tempOutputJson) }
        }
    }

    /**
     * Queries Gradle's lightweight [GradleProject] model (zero compilation, no task execution)
     * and returns ranked candidate build entry tasks suitable for `gwire snapshot <task>`.
     */
    fun listCandidateTasks(
        projectDir: Path,
        offline: Boolean = false,
        limit: Int = 20
    ): List<String> {
        val normalizedDir = projectDir.toAbsolutePath().normalize()
        val wrapperProps = normalizedDir.resolve("gradle/wrapper/gradle-wrapper.properties")
        if (!Files.isRegularFile(wrapperProps)) {
            throw GraphExtractionException(
                "Missing gradle/wrapper/gradle-wrapper.properties in $normalizedDir. " +
                    "Ensure this is a Gradle Wrapper project before running gwire."
            )
        }
        val connector = GradleConnector.newConnector().forProjectDirectory(normalizedDir.toFile())
        if (gradleVersionOverride != null) {
            connector.useGradleVersion(gradleVersionOverride)
        }
        return try {
            connector.connect().use { connection ->
                val modelBuilder = connection.model(GradleProject::class.java)
                if (offline) {
                    modelBuilder.withArguments("--offline")
                }
                val rootProject = modelBuilder.get()
                val collected = ArrayList<String>()
                fun walk(project: GradleProject) {
                    for (task in project.tasks) {
                        collected.add(task.path)
                    }
                    for (child in project.children) {
                        walk(child)
                    }
                }
                walk(rootProject)
                filterCandidateBuildTasks(collected, limit)
            }
        } catch (ex: Exception) {
            throw GraphExtractionException(
                "Failed to list Gradle candidate tasks in $normalizedDir: ${ex.message}",
                ex
            )
        }
    }

    companion object {
        const val INIT_SCRIPT_RESOURCE = "/gwire-extractor.init.gradle.kts"

        fun filterCandidateBuildTasks(allTaskPaths: Collection<String>, limit: Int = 20): List<String> {
            val ranked = LinkedHashMap<String, Int>()
            for (path in allTaskPaths) {
                val taskName = path.substringAfterLast(':')
                val score = scoreCandidateTask(path, taskName) ?: continue
                ranked[path] = minOf(ranked[path] ?: Int.MAX_VALUE, score)
            }
            return ranked.entries
                .sortedWith(compareBy<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .take(limit)
                .map { it.key }
        }

        private fun scoreCandidateTask(fullPath: String, taskName: String): Int? {
            val lower = taskName.lowercase()
            if (lower.contains("androidtest") || lower.contains("unittest") || lower.contains("screenshot")) {
                return null
            }
            val modulePath = fullPath.substringBeforeLast(':', missingDelimiterValue = "")
            val isAppLike = modulePath == ":app" || modulePath == ":sample" || modulePath.endsWith(":app")
            val isRoot = modulePath.isEmpty()
            return when {
                isAppLike && lower.startsWith("assemble") && lower.endsWith("debug") -> 1
                isAppLike && lower.startsWith("assemble") && lower != "assemble" -> 2
                isAppLike && lower == "assemble" -> 3
                !isRoot && lower.startsWith("assemble") && lower.endsWith("debug") -> 4
                lower == "assemble" -> 5
                lower.startsWith("assemble") -> 6
                lower == "jvmjar" -> 7
                lower == "jar" -> 8
                isRoot && lower == "build" -> 9
                lower == "build" -> 10
                else -> null
            }
        }

        fun loadInitScriptBytes(): ByteArray {
            val stream = GradleDaemonClient::class.java.getResourceAsStream(INIT_SCRIPT_RESOURCE)
                ?: throw GraphExtractionException("Embedded init script missing from classpath: $INIT_SCRIPT_RESOURCE")
            return stream.use { it.readAllBytes() }
        }

        internal fun normalizeProjectProperties(rawProps: List<String>): List<String> {
            val normalized = ArrayList<String>(rawProps.size)
            for (raw in rawProps) {
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) continue
                normalized.add(if (trimmed.startsWith("-P")) trimmed else "-P$trimmed")
            }
            return normalized.sorted()
        }
    }
}
