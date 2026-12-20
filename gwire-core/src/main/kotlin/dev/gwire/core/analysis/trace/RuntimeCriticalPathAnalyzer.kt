package dev.gwire.core.analysis.trace

import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.model.EdgeType
import dev.gwire.core.trace.model.ExecutionTrace
import dev.gwire.core.trace.model.TaskExecutionSpan
import dev.gwire.core.trace.model.TaskOutcome
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.max

@Serializable
enum class TraceJoinStatus {
    @SerialName("AVAILABLE")
    AVAILABLE,

    @SerialName("PARTIAL_JOIN")
    PARTIAL_JOIN,

    @SerialName("UNAVAILABLE")
    UNAVAILABLE
}

@Serializable
data class CriticalPathNode(
    val taskPath: String,
    val modulePath: String,
    val outcome: TaskOutcome,
    val durationMs: Long,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val cumulativeMs: Long
)

@Serializable
data class RuntimeCriticalPathReport(
    val status: TraceJoinStatus,
    val reason: String? = null,
    val wallClockMs: Long,
    val criticalPathMs: Long? = null,
    val totalTaskWorkMs: Long,
    val parallelismFactor: Double,
    val criticalPathSharePct: Double? = null,
    val matchedTraceTasks: Int = 0,
    val unmatchedTraceTasks: List<String> = emptyList(),
    val nodes: List<CriticalPathNode> = emptyList()
)

/**
 * Pure static+runtime DAG analyzer computing the **Runtime Critical Path (wall-clock)**.
 * Strictly distinct from static hop-count `longestChain` in `HotspotAnalyzer`.
 */
object RuntimeCriticalPathAnalyzer {
    fun analyze(trace: ExecutionTrace, index: GraphIndex?): RuntimeCriticalPathReport {
        val totalWorkMs = trace.tasks.sumOf { it.durationMs.coerceAtLeast(0L) }
        val safeWallMs = max(1L, trace.metadata.wallClockMs)
        val parallelism = roundTwoDecimals(totalWorkMs.toDouble() / safeWallMs.toDouble())

        if (index == null) {
            return RuntimeCriticalPathReport(
                status = TraceJoinStatus.UNAVAILABLE,
                reason = "NO_SNAPSHOT_JOINED",
                wallClockMs = trace.metadata.wallClockMs,
                criticalPathMs = null,
                totalTaskWorkMs = totalWorkMs,
                parallelismFactor = parallelism,
                criticalPathSharePct = null
            )
        }

        val spanByPath = HashMap<String, TaskExecutionSpan>(trace.tasks.size * 2)
        for (span in trace.tasks) {
            val prev = spanByPath[span.taskPath]
            if (prev == null || span.endEpochMs >= prev.endEpochMs) {
                spanByPath[span.taskPath] = span
            }
        }

        val matched = LinkedHashSet<String>()
        val unmatched = ArrayList<String>()
        for (taskPath in spanByPath.keys.sorted()) {
            if (taskPath in index.nodeByPath) {
                matched.add(taskPath)
            } else {
                unmatched.add(taskPath)
            }
        }

        if (matched.isEmpty()) {
            return RuntimeCriticalPathReport(
                status = TraceJoinStatus.UNAVAILABLE,
                reason = "NO_MATCHING_TASKS",
                wallClockMs = trace.metadata.wallClockMs,
                criticalPathMs = null,
                totalTaskWorkMs = totalWorkMs,
                parallelismFactor = parallelism,
                criticalPathSharePct = null,
                matchedTraceTasks = 0,
                unmatchedTraceTasks = unmatched
            )
        }

        // Execution order edges: upstream producer (edge.to) -> downstream consumer (edge.from),
        // excluding scheduling-only hints and finalizers.
        val dependents = HashMap<String, ArrayList<String>>(matched.size * 2)
        val inDegree = HashMap<String, Int>(matched.size * 2)
        for (task in matched) {
            inDegree[task] = 0
        }

        for (consumer in matched) {
            val edges = index.outgoingCausalEdges[consumer].orEmpty()
            val seenUpstreams = HashSet<String>()
            edges.forEach { edge ->
                if (edge.type == EdgeType.FINALIZER || edge.type == EdgeType.ORDERING_ONLY) return@forEach
                val upstream = edge.to
                if (upstream != consumer && upstream in matched && seenUpstreams.add(upstream)) {
                    dependents.getOrPut(upstream) { ArrayList() }.add(consumer)
                    inDegree[consumer] = (inDegree[consumer] ?: 0) + 1
                }
            }
        }

        val queue = ArrayDeque<String>()
        for (task in matched) {
            if ((inDegree[task] ?: 0) == 0) queue.add(task)
        }

        val topoOrder = ArrayList<String>(matched.size)
        while (queue.isNotEmpty()) {
            val u = queue.removeFirst()
            topoOrder.add(u)
            for (v in dependents[u].orEmpty()) {
                val rem = (inDegree[v] ?: 0) - 1
                inDegree[v] = rem
                if (rem == 0) queue.add(v)
            }
        }

        val dist = HashMap<String, Long>(matched.size * 2)
        val bestPrev = HashMap<String, String?>()
        for (u in topoOrder) {
            val dur = spanByPath[u]?.durationMs?.coerceAtLeast(0L) ?: 0L
            val currentDist = dist[u] ?: dur
            if (u !in dist) {
                dist[u] = dur
                bestPrev[u] = null
            }
            for (v in dependents[u].orEmpty()) {
                val vDur = spanByPath[v]?.durationMs?.coerceAtLeast(0L) ?: 0L
                val candidate = currentDist + vDur
                val existing = dist[v] ?: -1L
                if (candidate > existing) {
                    dist[v] = candidate
                    bestPrev[v] = u
                }
            }
        }

        var endTask: String? = null
        var bestTotal = -1L
        for (u in topoOrder) {
            val total = dist[u] ?: 0L
            if (total > bestTotal) {
                bestTotal = total
                endTask = u
            }
        }

        val chain = ArrayList<String>()
        var cursor = endTask
        val guard = HashSet<String>()
        while (cursor != null && guard.add(cursor)) {
            chain.add(cursor)
            cursor = bestPrev[cursor]
        }
        chain.reverse()

        val chainNodes = chain.mapNotNull { path ->
            val span = spanByPath[path] ?: return@mapNotNull null
            CriticalPathNode(
                taskPath = path,
                modulePath = span.modulePath,
                outcome = span.outcome,
                durationMs = span.durationMs,
                startEpochMs = span.startEpochMs,
                endEpochMs = span.endEpochMs,
                cumulativeMs = dist[path] ?: span.durationMs
            )
        }

        val critMs = bestTotal.coerceAtLeast(0L)
        val sharePct = roundTwoDecimals((critMs.toDouble() * 100.0) / safeWallMs.toDouble())
        val status = if (unmatched.isEmpty()) TraceJoinStatus.AVAILABLE else TraceJoinStatus.PARTIAL_JOIN
        val reason = if (unmatched.isEmpty()) null else "UNMATCHED_TRACE_TASKS"

        return RuntimeCriticalPathReport(
            status = status,
            reason = reason,
            wallClockMs = trace.metadata.wallClockMs,
            criticalPathMs = critMs,
            totalTaskWorkMs = totalWorkMs,
            parallelismFactor = parallelism,
            criticalPathSharePct = sharePct,
            matchedTraceTasks = matched.size,
            unmatchedTraceTasks = unmatched,
            nodes = chainNodes
        )
    }

    private fun roundTwoDecimals(value: Double): Double =
        kotlin.math.round(value * 100.0) / 100.0
}
