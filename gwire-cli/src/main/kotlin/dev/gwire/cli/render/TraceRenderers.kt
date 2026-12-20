package dev.gwire.cli.render

import com.github.ajalt.mordant.rendering.TextColors.cyan
import com.github.ajalt.mordant.rendering.TextColors.gray
import com.github.ajalt.mordant.rendering.TextColors.green
import com.github.ajalt.mordant.rendering.TextColors.red
import com.github.ajalt.mordant.rendering.TextColors.yellow
import com.github.ajalt.mordant.terminal.Terminal
import dev.gwire.core.analysis.trace.CacheDoctorReport
import dev.gwire.core.analysis.trace.RuntimeCriticalPathReport
import dev.gwire.core.analysis.trace.TraceJoinStatus
import dev.gwire.core.trace.collector.LiveRunResult
import dev.gwire.core.trace.model.ExecutionTrace
import dev.gwire.core.trace.model.SnapshotMatchKind
import dev.gwire.core.trace.model.TraceListEntry
import kotlinx.serialization.Serializable

@Serializable
internal data class RunJsonPayload(
    val exitCode: Int,
    val savedTraceFile: String? = null,
    val trace: ExecutionTrace,
    val criticalPath: RuntimeCriticalPathReport,
    val cacheDoctor: CacheDoctorReport
)

@Serializable
internal data class CacheDoctorJsonPayload(
    val status: String = "AVAILABLE",
    val reason: String? = null,
    val criticalPath: RuntimeCriticalPathReport? = null,
    val cacheDoctor: CacheDoctorReport? = null
)

/**
 * Mordant terminal renderers for `gwire run`, `gwire traces`, and `gwire cache-doctor`.
 */
internal object TraceRenderers {
    fun renderRunSummary(
        terminal: Terminal,
        result: LiveRunResult,
        criticalPath: RuntimeCriticalPathReport,
        cacheDoctor: CacheDoctorReport,
        topLimit: Int = 5
    ) {
        val m = result.trace.metadata
        val statusLabel = if (m.succeeded) green("SUCCEEDED") else red("FAILED")
        terminal.println()
        terminal.println(
            "$statusLabel  ${cyan(m.rootProject)}  " +
                "trace=${m.traceId}  wall=${m.wallClockMs}ms  CC=${m.configurationCache.name}"
        )
        terminal.println(
            gray(
                "Outcomes: executed=${cacheDoctor.executedCount}, fromCache=${cacheDoctor.fromCacheCount}, " +
                    "upToDate=${cacheDoctor.upToDateCount}, noSource=${cacheDoctor.noSourceCount}, " +
                    "skipped=${cacheDoctor.skippedCount}, failed=${cacheDoctor.failedCount} | " +
                    "snapshot=${m.snapshotId ?: "none"} (${m.snapshotMatchKind.name})"
            )
        )
        result.savedTraceFile?.let { file ->
            terminal.println(gray("Trace: $file"))
        }
        renderCriticalPathLine(terminal, criticalPath)
        if (cacheDoctor.rootCauses.isNotEmpty()) {
            terminal.println(cyan("Top Root Cache-Miss Triggers:"))
            renderRootCauses(terminal, cacheDoctor, topLimit)
        } else if (cacheDoctor.unattributedExecuted.isNotEmpty()) {
            terminal.println(
                yellow(
                    "Unattributed executed tasks (${cacheDoctor.unattributedExecuted.size}): " +
                        "no matching static snapshot joined (run 'gwire snapshot ${m.requestedTasks.firstOrNull() ?: "<root>"}' or pass --snapshot <id>)."
                )
            )
        }
    }

    fun renderTraceList(terminal: Terminal, entries: List<TraceListEntry>) {
        if (entries.isEmpty()) {
            terminal.println(yellow("No execution traces recorded. Run 'gwire run <task>' (e.g. :app:assembleDebug or assemble) first."))
            return
        }
        terminal.println(cyan("Recorded Execution Traces (${entries.size}):"))
        entries.forEach { e ->
            val ok = if (e.succeeded) green("OK") else red("FAIL")
            val match = when (e.snapshotMatchKind) {
                SnapshotMatchKind.EXPLICIT -> "explicit"
                SnapshotMatchKind.LATEST_REQUEST_MATCH -> "matched"
                SnapshotMatchKind.NONE -> "unjoined"
            }
            val snapShort = e.snapshotId?.take(8) ?: "-"
            terminal.println(
                "  ${e.traceId}  $ok  wall=${e.wallClockMs}ms  CC=${e.configurationCache.name}  " +
                    "exec=${e.executedCount} cache=${e.fromCacheCount} upToDate=${e.upToDateCount}  " +
                    "snap=$snapShort($match)  tasks=${e.requestedTasks.joinToString(" ")}"
            )
        }
    }

    fun renderCacheDoctor(
        terminal: Terminal,
        report: CacheDoctorReport,
        criticalPath: RuntimeCriticalPathReport,
        topLimit: Int
    ) {
        val status = if (report.succeeded) green("OK") else red("FAILED")
        terminal.println(
            "${cyan("Cache Doctor")}  trace=${report.traceId}  $status  " +
                "join=${report.joinStatus.name}  wall=${report.wallClockMs}ms  CC=${report.configurationCache.name}"
        )
        terminal.println(
            gray(
                "Outcomes: total=${report.totalTaskCount}, executed=${report.executedCount}, " +
                    "fromCache=${report.fromCacheCount}, upToDate=${report.upToDateCount}, " +
                    "noSource=${report.noSourceCount}, skipped=${report.skippedCount}, failed=${report.failedCount} | " +
                    "executedWork=${report.totalExecutedWorkMs}ms | sharedDownstream=${report.sharedDownstreamTasks}"
            )
        )
        renderCriticalPathLine(terminal, criticalPath)

        when (report.joinStatus) {
            TraceJoinStatus.UNAVAILABLE -> {
                terminal.println(
                    yellow(
                        "Join status UNAVAILABLE: executed tasks (${report.unattributedExecuted.size}) are UNATTRIBUTED " +
                            "without a matching static snapshot."
                    )
                )
            }
            TraceJoinStatus.PARTIAL_JOIN -> {
                if (report.unmatchedExecutedTasks.isNotEmpty()) {
                    terminal.println(
                        yellow("Partial join: ${report.unmatchedExecutedTasks.size} executed tasks absent from static snapshot.")
                    )
                }
            }
            TraceJoinStatus.AVAILABLE -> Unit
        }

        if (report.rootCauses.isNotEmpty()) {
            terminal.println(cyan("Root Cache-Miss Triggers (ranked by cascadingWorkMs):"))
            renderRootCauses(terminal, report, topLimit)
        } else if (report.executedCount == 0 && report.failedCount == 0) {
            terminal.println(green("Zero cache misses: all tasks reused cached or up-to-date outputs."))
        }

        if (report.reasonGroups.isNotEmpty()) {
            terminal.println(cyan("Execution Reason Groups:"))
            report.reasonGroups.take(topLimit).forEach { g ->
                terminal.println(
                    "  [${g.kind.name}] ${g.propertyKey}: ${g.taskCount} tasks (${g.totalWorkMs}ms)"
                )
            }
        }

        if (report.nonIncrementalCompiles.isNotEmpty()) {
            terminal.println(yellow("Non-Incremental Compiles (${report.nonIncrementalCompiles.size}):"))
            report.nonIncrementalCompiles.take(topLimit).forEach { c ->
                terminal.println(
                    "  ${c.taskPath}  ${c.durationMs}ms  [${c.classification.name}]"
                )
            }
        }
    }

    private fun renderCriticalPathLine(terminal: Terminal, cp: RuntimeCriticalPathReport) {
        when (cp.status) {
            TraceJoinStatus.AVAILABLE, TraceJoinStatus.PARTIAL_JOIN -> {
                terminal.println(
                    cyan("Runtime Critical Path (wall-clock): ") +
                        "${cp.criticalPathMs}ms (${cp.criticalPathSharePct}% of wall, " +
                        "parallelism=${cp.parallelismFactor}x, chain=${cp.nodes.size} tasks, join=${cp.status.name})"
                )
            }
            TraceJoinStatus.UNAVAILABLE -> {
                terminal.println(
                    gray("Runtime Critical Path (wall-clock): UNAVAILABLE (${cp.reason ?: "NO_SNAPSHOT_JOINED"}, parallelism=${cp.parallelismFactor}x)")
                )
            }
        }
    }

    private fun renderRootCauses(terminal: Terminal, report: CacheDoctorReport, topLimit: Int) {
        report.rootCauses.take(topLimit).forEach { root ->
            terminal.println(
                "  ${root.taskPath}  self=${root.selfDurationMs}ms  " +
                    "cascadingWork=${root.cascadingWorkMs}ms  wallSpan=${root.cascadingWallSpanMs}ms  " +
                    "downstream=${root.downstreamTaskCount} (shared=${root.sharedDownstreamTaskCount})  " +
                    "[${root.primaryReasonKind.name}: ${root.primaryReasonKey}]"
            )
        }
    }
}
