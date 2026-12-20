package dev.gwire.core.analysis.diff

import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.TaskGraphSnapshot
import kotlinx.serialization.Serializable

@Serializable
data class ExecutedTaskRecord(
    val path: String,
    val startTimeMs: Long,
    val endTimeMs: Long
)

@Serializable
enum class VerificationMode {
    SAME_ROOT,
    SUB_ROOT
}

@Serializable
data class HappensBeforeViolation(
    val producerTask: String,
    val consumerTask: String,
    val edgeType: EdgeType,
    val provenance: EdgeProvenance,
    val producerEndTimeMs: Long,
    val consumerStartTimeMs: Long,
    val overlapMs: Long
)

@Serializable
data class HappensBeforeReport(
    val mode: VerificationMode,
    val staticNodeCount: Int,
    val executedNodeCount: Int,
    val missingFromStatic: List<String>,
    val unexecutedStaticNodes: List<String>,
    val checkedEdgeCount: Int,
    val violations: List<HappensBeforeViolation>
) {
    val nodeSetValid: Boolean
        get() = missingFromStatic.isEmpty() &&
            (mode == VerificationMode.SUB_ROOT || unexecutedStaticNodes.isEmpty())

    val isConsistent: Boolean
        get() = nodeSetValid && violations.isEmpty()
}

/**
 * Pure verifier checking static task-graph node coverage and Happens-Before ordering
 * (`Producer.endTimeMs <= Consumer.startTimeMs`) against executed task timings.
 */
object HappensBeforeVerifier {
    private val dependencyEdgeTypes = setOf(
        EdgeType.EXPLICIT_DEPENDS,
        EdgeType.ARTIFACT_BRIDGE,
        EdgeType.TRANSFORM_BRIDGE
    )

    private val violationComparator = compareBy<HappensBeforeViolation>(
        { it.consumerTask },
        { it.producerTask },
        { it.edgeType.name }
    )

    fun verify(
        snapshot: TaskGraphSnapshot,
        executedTasks: List<ExecutedTaskRecord>,
        mode: VerificationMode = VerificationMode.SAME_ROOT
    ): HappensBeforeReport {
        val staticPaths = HashSet<String>(snapshot.nodes.size * 2)
        for ((path) in snapshot.nodes) {
            staticPaths.add(path)
        }

        val executedByPath = HashMap<String, ExecutedTaskRecord>(executedTasks.size * 2)
        for (record in executedTasks) {
            executedByPath[record.path] = record
        }

        val missingFromStatic = ArrayList<String>()
        for (executedPath in executedByPath.keys) {
            if (executedPath !in staticPaths) {
                missingFromStatic.add(executedPath)
            }
        }
        missingFromStatic.sort()

        val unexecutedStaticNodes = ArrayList<String>()
        for (staticPath in staticPaths) {
            if (staticPath !in executedByPath) {
                unexecutedStaticNodes.add(staticPath)
            }
        }
        unexecutedStaticNodes.sort()

        var checkedEdgeCount = 0
        val violations = ArrayList<HappensBeforeViolation>()
        for ((from, to, type, provenance) in snapshot.edges) {
            if (type !in dependencyEdgeTypes) continue
            val producer = executedByPath[to] ?: continue
            val consumer = executedByPath[from] ?: continue
            checkedEdgeCount++
            if (producer.endTimeMs > consumer.startTimeMs) {
                violations.add(
                    HappensBeforeViolation(
                        producerTask = to,
                        consumerTask = from,
                        edgeType = type,
                        provenance = provenance,
                        producerEndTimeMs = producer.endTimeMs,
                        consumerStartTimeMs = consumer.startTimeMs,
                        overlapMs = producer.endTimeMs - consumer.startTimeMs
                    )
                )
            }
        }
        violations.sortWith(violationComparator)

        return HappensBeforeReport(
            mode = mode,
            staticNodeCount = staticPaths.size,
            executedNodeCount = executedByPath.size,
            missingFromStatic = missingFromStatic,
            unexecutedStaticNodes = unexecutedStaticNodes,
            checkedEdgeCount = checkedEdgeCount,
            violations = violations
        )
    }
}
