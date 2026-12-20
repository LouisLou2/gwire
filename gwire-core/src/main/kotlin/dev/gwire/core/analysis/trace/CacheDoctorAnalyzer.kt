package dev.gwire.core.analysis.trace

import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.model.EdgeType
import dev.gwire.core.trace.model.ExecutionTrace
import dev.gwire.core.trace.model.TaskExecutionSpan
import dev.gwire.core.trace.model.TaskOutcome

/**
 * Pure static+trace analyzer classifying `EXECUTED` / `FAILED` tasks into [CacheMissClassification.ROOT_CAUSE],
 * [CacheMissClassification.CASCADING_MISS], or [CacheMissClassification.UNATTRIBUTED], with exact diamond
 * shared-downstream accounting and structured reason grouping.
 */
object CacheDoctorAnalyzer {
    fun analyze(trace: ExecutionTrace, index: GraphIndex?): CacheDoctorReport {
        val rootProject = index?.snapshot?.rootProject ?: trace.metadata.rootProject
        val counts = countOutcomes(trace.tasks)
        val activeSpans = trace.tasks
            .filter { it.outcome == TaskOutcome.EXECUTED || it.outcome == TaskOutcome.FAILED }
            .associateBy { it.taskPath }
        val totalExecutedWorkMs = activeSpans.values.sumOf { it.durationMs.coerceAtLeast(0L) }
        val allTracePaths = trace.tasks.map { it.taskPath }.distinct().sorted()

        if (index == null) {
            return buildUnjoinedReport(trace, counts, activeSpans.values.toList(), totalExecutedWorkMs, allTracePaths, rootProject)
        }

        val mappedExecuted = activeSpans.keys.filter { it in index.nodeByPath }.toSet()
        val unmatchedTraceTasks = allTracePaths.filter { it !in index.nodeByPath }
        val unmatchedExecuted = activeSpans.keys.filter { it !in index.nodeByPath }.sorted()
        // Align joinStatus and unmatchedTraceTasks with RuntimeCriticalPathAnalyzer so Timeline and Cache Doctor agree.
        val joinStatus = when {
            allTracePaths.isNotEmpty() && unmatchedTraceTasks.size == allTracePaths.size -> TraceJoinStatus.UNAVAILABLE
            unmatchedTraceTasks.isNotEmpty() -> TraceJoinStatus.PARTIAL_JOIN
            else -> TraceJoinStatus.AVAILABLE
        }

        val directUpstreams = HashMap<String, List<String>>(mappedExecuted.size * 2)
        val execDependents = HashMap<String, ArrayList<String>>(mappedExecuted.size * 2)
        for (task in mappedExecuted) {
            val edges = index.outgoingCausalEdges[task].orEmpty()
            val up = LinkedHashSet<String>()
            edges.forEach { edge ->
                if (edge.type == EdgeType.FINALIZER || edge.type == EdgeType.ORDERING_ONLY) return@forEach
                if (edge.to != task && edge.to in mappedExecuted) {
                    up.add(edge.to)
                    execDependents.getOrPut(edge.to) { ArrayList() }.add(task)
                }
            }
            directUpstreams[task] = up.sorted()
        }

        val rootSet = mappedExecuted.filter { directUpstreams[it].isNullOrEmpty() }.toSet()
        val downstreamByRoot = HashMap<String, LinkedHashSet<String>>()
        val rootsByDownstream = HashMap<String, ArrayList<String>>()

        for (root in rootSet.sorted()) {
            val visited = LinkedHashSet<String>()
            val queue = ArrayDeque<String>()
            for (dep in execDependents[root].orEmpty()) {
                if (dep != root && visited.add(dep)) queue.add(dep)
            }
            while (queue.isNotEmpty()) {
                val cur = queue.removeFirst()
                for (next in execDependents[cur].orEmpty()) {
                    if (next != root && visited.add(next)) queue.add(next)
                }
            }
            downstreamByRoot[root] = visited
            for (c in visited) {
                rootsByDownstream.getOrPut(c) { ArrayList() }.add(root)
            }
        }

        val rootSummaries = rootSet.map { root ->
            buildRootSummary(
                rootSpan = activeSpans.getValue(root),
                downstream = downstreamByRoot[root].orEmpty(),
                activeSpans = activeSpans,
                rootsByDownstream = rootsByDownstream,
                rootProject = rootProject
            )
        }.sortedWith(compareByDescending<RootCauseSummary> { it.cascadingWorkMs }.thenBy { it.taskPath })

        val cascadingMisses = mappedExecuted
            .filter { it !in rootSet }
            .sorted()
            .map { path ->
                val span = activeSpans.getValue(path)
                TaskMissAttribution(
                    taskPath = path,
                    modulePath = span.modulePath,
                    outcome = span.outcome,
                    durationMs = span.durationMs,
                    isIncremental = span.isIncremental,
                    classification = CacheMissClassification.CASCADING_MISS,
                    directExecutedUpstreams = directUpstreams[path].orEmpty(),
                    attributedRootCauses = rootsByDownstream[path].orEmpty().sorted(),
                    executionReasons = ExecutionReasonParser.cleanReasons(span.executionReasons, rootProject)
                )
            }

        return CacheDoctorReport(
            traceId = trace.metadata.traceId,
            joinStatus = joinStatus,
            configurationCache = trace.metadata.configurationCache,
            succeeded = trace.metadata.succeeded,
            wallClockMs = trace.metadata.wallClockMs,
            totalExecutedWorkMs = totalExecutedWorkMs,
            totalTaskCount = trace.tasks.size,
            executedCount = counts[0],
            fromCacheCount = counts[1],
            upToDateCount = counts[2],
            noSourceCount = counts[3],
            skippedCount = counts[4],
            failedCount = counts[5],
            sharedDownstreamTasks = rootsByDownstream.values.count { it.size >= 2 },
            unmatchedTraceTasks = unmatchedTraceTasks,
            unmatchedExecutedTasks = unmatchedExecuted,
            rootCauses = rootSummaries,
            cascadingMisses = cascadingMisses,
            unattributedExecuted = unmatchedExecuted.map { toUnattributed(activeSpans.getValue(it), rootProject) },
            reasonGroups = ExecutionReasonParser.groupReasons(activeSpans.values, rootProject),
            nonIncrementalCompiles = ExecutionReasonParser.findNonIncrementalCompiles(activeSpans.values, rootSet, index, rootProject)
        )
    }

    private fun buildUnjoinedReport(
        trace: ExecutionTrace,
        counts: IntArray,
        active: List<TaskExecutionSpan>,
        totalExecutedWorkMs: Long,
        allTracePaths: List<String>,
        rootProject: String?
    ): CacheDoctorReport {
        val sorted = active.sortedBy { it.taskPath }
        return CacheDoctorReport(
            traceId = trace.metadata.traceId,
            joinStatus = TraceJoinStatus.UNAVAILABLE,
            configurationCache = trace.metadata.configurationCache,
            succeeded = trace.metadata.succeeded,
            wallClockMs = trace.metadata.wallClockMs,
            totalExecutedWorkMs = totalExecutedWorkMs,
            totalTaskCount = trace.tasks.size,
            executedCount = counts[0],
            fromCacheCount = counts[1],
            upToDateCount = counts[2],
            noSourceCount = counts[3],
            skippedCount = counts[4],
            failedCount = counts[5],
            sharedDownstreamTasks = 0,
            unmatchedTraceTasks = allTracePaths,
            unmatchedExecutedTasks = sorted.map { it.taskPath },
            unattributedExecuted = sorted.map { toUnattributed(it, rootProject) },
            reasonGroups = ExecutionReasonParser.groupReasons(sorted, rootProject),
            nonIncrementalCompiles = ExecutionReasonParser.findNonIncrementalCompiles(sorted, emptySet(), null, rootProject)
        )
    }

    private fun buildRootSummary(
        rootSpan: TaskExecutionSpan,
        downstream: Set<String>,
        activeSpans: Map<String, TaskExecutionSpan>,
        rootsByDownstream: Map<String, List<String>>,
        rootProject: String?
    ): RootCauseSummary {
        var downstreamWork = 0L
        var shared = 0
        var minStart = rootSpan.startEpochMs
        var maxEnd = rootSpan.endEpochMs

        for (path in downstream) {
            val span = activeSpans[path] ?: continue
            downstreamWork += span.durationMs.coerceAtLeast(0L)
            if ((rootsByDownstream[path]?.size ?: 0) >= 2) shared++
            if (span.startEpochMs < minStart) minStart = span.startEpochMs
            if (span.endEpochMs > maxEnd) maxEnd = span.endEpochMs
        }

        val cleanedReasons = ExecutionReasonParser.cleanReasons(rootSpan.executionReasons, rootProject)
        val parsed = cleanedReasons.firstOrNull()?.let { ExecutionReasonParser.parse(it, rootProject) }
        val selfDur = rootSpan.durationMs.coerceAtLeast(0L)
        return RootCauseSummary(
            taskPath = rootSpan.taskPath,
            modulePath = rootSpan.modulePath,
            outcome = rootSpan.outcome,
            selfDurationMs = selfDur,
            isIncremental = rootSpan.isIncremental,
            primaryReasonKind = parsed?.kind ?: ReasonKind.OTHER,
            primaryReasonKey = parsed?.propertyKey ?: "unspecified",
            executionReasons = cleanedReasons,
            downstreamTaskCount = downstream.size,
            exclusiveDownstreamTaskCount = downstream.size - shared,
            sharedDownstreamTaskCount = shared,
            downstreamWorkMs = downstreamWork,
            cascadingWorkMs = selfDur + downstreamWork,
            cascadingWallSpanMs = (maxEnd - minStart).coerceAtLeast(0L),
            sampleDownstreamTasks = downstream.sorted()
        )
    }

    private fun toUnattributed(span: TaskExecutionSpan, rootProject: String?) = TaskMissAttribution(
        taskPath = span.taskPath,
        modulePath = span.modulePath,
        outcome = span.outcome,
        durationMs = span.durationMs,
        isIncremental = span.isIncremental,
        classification = CacheMissClassification.UNATTRIBUTED,
        executionReasons = ExecutionReasonParser.cleanReasons(span.executionReasons, rootProject)
    )

    private fun countOutcomes(tasks: List<TaskExecutionSpan>): IntArray {
        val counts = IntArray(6)
        tasks.forEach { span ->
            counts[span.outcome.ordinal]++
        }
        return counts
    }
}
