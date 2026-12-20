package dev.gwire.core.trace.collector

import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.trace.model.DownloadSummary
import dev.gwire.core.trace.model.ProjectConfigSpan
import dev.gwire.core.trace.model.TaskExecutionSpan
import dev.gwire.core.trace.model.TaskOutcome
import dev.gwire.core.trace.model.TransformExecutionSpan
import org.gradle.tooling.events.FailureResult
import org.gradle.tooling.events.ProgressEvent
import org.gradle.tooling.events.configuration.ProjectConfigurationFinishEvent
import org.gradle.tooling.events.configuration.ProjectConfigurationSuccessResult
import org.gradle.tooling.events.download.FileDownloadFinishEvent
import org.gradle.tooling.events.task.TaskExecutionResult
import org.gradle.tooling.events.task.TaskFailureResult
import org.gradle.tooling.events.task.TaskFinishEvent
import org.gradle.tooling.events.task.TaskSkippedResult
import org.gradle.tooling.events.task.TaskSuccessResult
import org.gradle.tooling.events.transform.TransformFinishEvent
import org.gradle.tooling.events.transform.TransformSuccessResult
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe accumulator translating Tooling API [ProgressEvent]s into serializable spans.
 */
internal class LiveEventRecorder {
    private val taskSpans = ConcurrentLinkedQueue<TaskExecutionSpan>()
    private val transformSpans = ConcurrentLinkedQueue<TransformExecutionSpan>()
    private val configSpans = ConcurrentLinkedQueue<ProjectConfigSpan>()
    private val downloadCount = AtomicInteger(0)
    private val downloadBytes = AtomicLong(0L)
    private val downloadDurationMs = AtomicLong(0L)
    private val downloadFailures = AtomicInteger(0)

    fun onEvent(event: ProgressEvent) {
        when (event) {
            is TaskFinishEvent -> recordTask(event)
            is TransformFinishEvent -> recordTransform(event)
            is ProjectConfigurationFinishEvent -> recordConfig(event)
            is FileDownloadFinishEvent -> recordDownload(event)
        }
    }

    fun tasks(): List<TaskExecutionSpan> = taskSpans.toList()

    fun transforms(): List<TransformExecutionSpan> = transformSpans.toList()

    fun projectConfigs(): List<ProjectConfigSpan> = configSpans.toList()

    fun downloadSummary(): DownloadSummary = DownloadSummary(
        count = downloadCount.get(),
        totalBytes = downloadBytes.get(),
        totalDurationMs = downloadDurationMs.get(),
        failedCount = downloadFailures.get()
    )

    private fun recordTask(event: TaskFinishEvent) {
        val res = event.result
        val start = res.startTime
        val end = res.endTime.coerceAtLeast(start)
        val path = event.descriptor.taskPath
        val outcome = when (res) {
            is TaskFailureResult -> TaskOutcome.FAILED
            is TaskSkippedResult -> if (res.skipMessage == "NO-SOURCE") TaskOutcome.NO_SOURCE else TaskOutcome.SKIPPED
            is TaskSuccessResult -> when {
                res.isFromCache -> TaskOutcome.FROM_CACHE
                res.isUpToDate -> TaskOutcome.UP_TO_DATE
                else -> TaskOutcome.EXECUTED
            }
            else -> TaskOutcome.EXECUTED
        }
        val execRes = res as? TaskExecutionResult
        val reasons = execRes?.executionReasons
            .orEmpty()
            .take(MAX_REASONS_PER_TASK)
            .map { it.take(MAX_REASON_CHARS) }
        val failureMsg = (res as? TaskFailureResult)?.failures
            ?.firstOrNull()
            ?.let { f -> (f.message ?: f.description)?.take(MAX_FAILURE_CHARS) }

        taskSpans.add(
            TaskExecutionSpan(
                taskPath = path,
                modulePath = GraphIndex.extractModulePath(path),
                startEpochMs = start,
                endEpochMs = end,
                durationMs = end - start,
                outcome = outcome,
                isIncremental = execRes?.isIncremental ?: false,
                executionReasons = reasons,
                failureMessage = failureMsg
            )
        )
    }

    private fun recordTransform(event: TransformFinishEvent) {
        val res = event.result
        val start = res.startTime
        val end = res.endTime.coerceAtLeast(start)
        transformSpans.add(
            TransformExecutionSpan(
                transformerName = event.descriptor.transformer.displayName,
                subjectName = event.descriptor.subject.displayName,
                startEpochMs = start,
                endEpochMs = end,
                durationMs = end - start,
                succeeded = res is TransformSuccessResult
            )
        )
    }

    private fun recordConfig(event: ProjectConfigurationFinishEvent) {
        val res = event.result
        val start = res.startTime
        val end = res.endTime.coerceAtLeast(start)
        configSpans.add(
            ProjectConfigSpan(
                projectPath = event.descriptor.project.projectPath,
                startEpochMs = start,
                endEpochMs = end,
                durationMs = end - start,
                succeeded = res is ProjectConfigurationSuccessResult
            )
        )
    }

    private fun recordDownload(event: FileDownloadFinishEvent) {
        val res = event.result
        downloadCount.incrementAndGet()
        downloadBytes.addAndGet(res.bytesDownloaded.coerceAtLeast(0L))
        downloadDurationMs.addAndGet((res.endTime - res.startTime).coerceAtLeast(0L))
        if (res is FailureResult) {
            downloadFailures.incrementAndGet()
        }
    }

    companion object {
        private const val MAX_REASONS_PER_TASK = 32
        private const val MAX_REASON_CHARS = 512
        const val MAX_FAILURE_CHARS = 1_024
    }
}
