package dev.gwire.core.trace.collector

import dev.gwire.core.cache.GitMetadataReader
import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.model.GraphExtractionException
import dev.gwire.core.trace.model.ExecutionTrace
import dev.gwire.core.trace.model.TraceCodec
import dev.gwire.core.trace.model.TraceMetadata
import dev.gwire.core.trace.store.TraceStore
import org.gradle.tooling.GradleConnector
import org.gradle.tooling.events.OperationType
import org.gradle.tooling.events.ProgressListener
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.EnumSet

/**
 * Invokes real Gradle builds via Tooling API with ZERO `--init-script` and ZERO `--info`,
 * preserving Configuration Cache hits while capturing task/transform/config/download telemetry.
 */
class LiveTraceCollector(
    private val traceStoreFactory: (Path) -> TraceStore = { dir -> TraceStore(dir.resolve(".gradle/gwire-cache")) }
) {
    fun run(request: LiveRunRequest): LiveRunResult {
        require(request.requestedTasks.isNotEmpty()) { "At least one task is required for gwire run." }
        LiveRunSupport.rejectForbiddenTelemetryArguments(request.gradleArguments)

        val normalizedDir = request.projectDir.toAbsolutePath().normalize()
        val wrapperProps = normalizedDir.resolve("gradle/wrapper/gradle-wrapper.properties")
        if (!Files.isRegularFile(wrapperProps)) {
            throw GraphExtractionException(
                "Missing gradle/wrapper/gradle-wrapper.properties in $normalizedDir. " +
                    "Ensure this is a Gradle Wrapper project before running gwire."
            )
        }

        val recorder = LiveEventRecorder()
        val ccObserver = ConfigurationCacheLineObserver(
            explicitDisabled = request.gradleArguments.any { it.trim() == "--no-configuration-cache" },
            downstream = request.stdoutConsumer
        )
        val stderrTee = ConfigurationCacheLineObserver(
            explicitDisabled = false,
            downstream = request.stderrConsumer
        )

        val buildStartMs = System.currentTimeMillis()
        var succeeded = true
        var failureSummary: String? = null

        val connector = GradleConnector.newConnector().forProjectDirectory(normalizedDir.toFile())
        if (request.gradleVersionOverride != null) {
            connector.useGradleVersion(request.gradleVersionOverride)
        }

        try {
            connector.connect().use { connection ->
                val launcher = connection.newBuild()
                    .forTasks(*request.requestedTasks.toTypedArray())
                if (request.gradleArguments.isNotEmpty()) {
                    launcher.withArguments(request.gradleArguments)
                }
                launcher.setStandardOutput(ccObserver)
                launcher.setStandardError(stderrTee)

                val listener = ProgressListener { event -> recorder.onEvent(event) }
                launcher.addProgressListener(
                    listener,
                    EnumSet.of(
                        OperationType.TASK,
                        OperationType.TRANSFORM,
                        OperationType.PROJECT_CONFIGURATION,
                        OperationType.FILE_DOWNLOAD
                    )
                )
                launcher.run()
            }
        } catch (ex: Exception) {
            succeeded = false
            failureSummary = (ex.message ?: ex::class.simpleName ?: "Build failed")
                .take(LiveEventRecorder.MAX_FAILURE_CHARS)
        } finally {
            runCatching { ccObserver.close() }
            runCatching { stderrTee.close() }
        }

        val buildEndMs = System.currentTimeMillis().coerceAtLeast(buildStartMs)
        val cacheMgr = SnapshotCacheManager(projectDir = normalizedDir)
        val association = TraceStore.resolveSnapshotAssociation(
            cacheManager = cacheMgr,
            requestedTasks = request.requestedTasks,
            explicitSnapshotId = request.explicitSnapshotId,
            projectProperties = LiveRunSupport.extractProjectProperties(request.gradleArguments)
        )
        val gitInfo = GitMetadataReader.read(normalizedDir)
        val nowInstant = Instant.now()
        val trace = TraceCodec.normalize(
            ExecutionTrace(
                metadata = TraceMetadata(
                    traceId = TraceCodec.generateTraceId(nowInstant),
                    snapshotId = association.snapshotId,
                    snapshotMatchKind = association.matchKind,
                    configHash = association.configHash,
                    rootProject = LiveRunSupport.readRootProjectName(normalizedDir),
                    recordedAt = nowInstant.toString(),
                    requestedTasks = request.requestedTasks,
                    flags = TraceCodec.sanitizeFlags(request.gradleArguments),
                    wallClockMs = buildEndMs - buildStartMs,
                    buildStartEpochMs = buildStartMs,
                    buildEndEpochMs = buildEndMs,
                    configurationCache = ccObserver.outcome,
                    configurationCacheDetail = ccObserver.detail,
                    gradleVersion = LiveRunSupport.readWrapperGradleVersion(wrapperProps),
                    gitBranch = gitInfo.branch,
                    gitShortSha = gitInfo.shortSha,
                    succeeded = succeeded,
                    failureSummary = failureSummary
                ),
                tasks = recorder.tasks(),
                transforms = recorder.transforms(),
                projectConfigs = recorder.projectConfigs(),
                downloads = recorder.downloadSummary()
            )
        )

        val savedFile = if (request.persistTrace) traceStoreFactory(normalizedDir).save(trace) else null
        return LiveRunResult(
            trace = trace,
            savedTraceFile = savedFile,
            exitCode = if (succeeded) 0 else 1
        )
    }
}
