package dev.gwire.core

import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.trace.CacheDoctorAnalyzer
import dev.gwire.core.analysis.trace.CacheMissClassification
import dev.gwire.core.analysis.trace.ExecutionReasonParser
import dev.gwire.core.analysis.trace.ReasonKind
import dev.gwire.core.analysis.trace.RuntimeCriticalPathAnalyzer
import dev.gwire.core.analysis.trace.TraceJoinStatus
import dev.gwire.core.model.EdgeProvenance
import dev.gwire.core.model.EdgeType
import dev.gwire.core.model.GraphEdge
import dev.gwire.core.model.GraphNode
import dev.gwire.core.model.TaskGraphSnapshot
import dev.gwire.core.trace.collector.ConfigurationCacheLineObserver
import dev.gwire.core.trace.collector.LiveRunRequest
import dev.gwire.core.trace.collector.LiveRunSupport
import dev.gwire.core.trace.collector.LiveTraceCollector
import dev.gwire.core.trace.model.ConfigurationCacheOutcome
import dev.gwire.core.trace.model.ExecutionTrace
import dev.gwire.core.trace.model.TaskExecutionSpan
import dev.gwire.core.trace.model.TaskOutcome
import dev.gwire.core.trace.model.TraceMetadata
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RuntimeTraceAnalyzersTest {
    private fun diamondSnapshot(): TaskGraphSnapshot {
        val nodes = listOf(
            GraphNode(":app:assemble", ":app", "DefaultTask", 0, 2),
            GraphNode(":featA:compileKotlin", ":featA", "org.jetbrains.kotlin.gradle.tasks.KotlinCompile", 1, 1),
            GraphNode(":featB:compileKotlin", ":featB", "org.jetbrains.kotlin.gradle.tasks.KotlinCompile", 1, 1),
            GraphNode(":core:compileKotlin", ":core", "org.jetbrains.kotlin.gradle.tasks.KotlinCompile", 2, 0),
            GraphNode(":other:compileKotlin", ":other", "org.jetbrains.kotlin.gradle.tasks.KotlinCompile", 1, 0),
            GraphNode(":app:lint", ":app", "DefaultTask", 0, 1)
        )
        val edges = listOf(
            GraphEdge(":app:assemble", ":featA:compileKotlin", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, "implementation", true),
            GraphEdge(":app:assemble", ":featB:compileKotlin", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, "implementation", true),
            GraphEdge(":featA:compileKotlin", ":core:compileKotlin", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, "implementation", true),
            GraphEdge(":featB:compileKotlin", ":core:compileKotlin", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, "implementation", true),
            GraphEdge(":app:assemble", ":other:compileKotlin", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, "implementation", true),
            // Non-causal ordering hint must never propagate critical path or cache miss
            GraphEdge(":app:lint", ":core:compileKotlin", EdgeType.ORDERING_ONLY, EdgeProvenance.OBSERVED, null, true)
        )
        return TaskGraphSnapshot(
            schemaVersion = 1,
            rootProject = "diamond",
            requestedTasks = listOf(":app:assemble"),
            modulePlugins = emptyMap(),
            moduleEdges = emptyList(),
            nodes = nodes,
            edges = edges
        )
    }

    private fun traceWith(
        spans: List<TaskExecutionSpan>,
        wallClockMs: Long = 1_000L,
        succeeded: Boolean = true,
        cc: ConfigurationCacheOutcome = ConfigurationCacheOutcome.HIT
    ): ExecutionTrace = ExecutionTrace(
        metadata = TraceMetadata(
            traceId = "20261213-091500-cafe1234",
            rootProject = "diamond",
            recordedAt = "2026-12-13T09:15:00Z",
            requestedTasks = listOf(":app:assemble"),
            wallClockMs = wallClockMs,
            buildStartEpochMs = 1_000L,
            buildEndEpochMs = 1_000L + wallClockMs,
            configurationCache = cc,
            succeeded = succeeded
        ),
        tasks = spans
    )

    @Test
    fun `collector rejects forbidden init-script and info flags and observes CC lines`() {
        assertThrows(IllegalArgumentException::class.java) {
            LiveRunSupport.rejectForbiddenTelemetryArguments(listOf("--init-script", "foo.gradle.kts"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            LiveRunSupport.rejectForbiddenTelemetryArguments(listOf("--info"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            LiveRunSupport.rejectForbiddenTelemetryArguments(listOf("-i"))
        }
        val collector = LiveTraceCollector()
        assertThrows(IllegalArgumentException::class.java) {
            collector.run(
                LiveRunRequest(
                    projectDir = java.nio.file.Path.of("."),
                    requestedTasks = listOf("help"),
                    gradleArguments = listOf("--info")
                )
            )
        }
        LiveRunSupport.rejectForbiddenTelemetryArguments(listOf("--configuration-cache", "--offline", "-Pfoo=bar"))

        val forwarded = mutableListOf<String>()
        val observer = ConfigurationCacheLineObserver(explicitDisabled = false) { forwarded.add(it) }
        observer.write("Reusing configuration cache.\n> Task :app:assemble UP-TO-DATE\n".toByteArray())
        observer.close()
        assertEquals(ConfigurationCacheOutcome.HIT, observer.outcome)
        assertEquals(2, forwarded.size)
    }

    @Test
    fun `runtime critical path handles diamond DAGs partial joins unavailable and 0ms fast builds`() {
        val index = GraphIndex.from(diamondSnapshot())
        val trace = traceWith(
            wallClockMs = 900L,
            spans = listOf(
                TaskExecutionSpan(":core:compileKotlin", ":core", 1_000L, 1_300L, 300L, TaskOutcome.EXECUTED),
                TaskExecutionSpan(":featA:compileKotlin", ":featA", 1_300L, 1_750L, 450L, TaskOutcome.EXECUTED),
                TaskExecutionSpan(":featB:compileKotlin", ":featB", 1_300L, 1_400L, 100L, TaskOutcome.UP_TO_DATE),
                TaskExecutionSpan(":other:compileKotlin", ":other", 1_000L, 1_200L, 200L, TaskOutcome.FROM_CACHE),
                TaskExecutionSpan(":app:assemble", ":app", 1_750L, 1_900L, 150L, TaskOutcome.EXECUTED),
                TaskExecutionSpan(":build-logic:compileKotlin", ":build-logic", 950L, 990L, 40L, TaskOutcome.EXECUTED)
            )
        )

        val partial = RuntimeCriticalPathAnalyzer.analyze(trace, index)
        assertEquals(TraceJoinStatus.PARTIAL_JOIN, partial.status)
        assertEquals(listOf(":build-logic:compileKotlin"), partial.unmatchedTraceTasks)
        assertEquals(900L, partial.criticalPathMs) // 300 + 450 + 150
        assertEquals(
            listOf(":core:compileKotlin", ":featA:compileKotlin", ":app:assemble"),
            partial.nodes.map { it.taskPath }
        )

        val unjoined = RuntimeCriticalPathAnalyzer.analyze(trace, null)
        assertEquals(TraceJoinStatus.UNAVAILABLE, unjoined.status)
        assertNull(unjoined.criticalPathMs)

        // Zero-duration fast build must never produce NaN/Inf
        val zeroTrace = traceWith(
            wallClockMs = 0L,
            spans = listOf(TaskExecutionSpan(":app:assemble", ":app", 1_000L, 1_000L, 0L, TaskOutcome.UP_TO_DATE))
        )
        val fastReport = RuntimeCriticalPathAnalyzer.analyze(zeroTrace, index)
        assertEquals(TraceJoinStatus.AVAILABLE, fastReport.status)
        assertEquals(0L, fastReport.criticalPathMs)
        assertTrue(fastReport.parallelismFactor.isFinite())
    }

    @Test
    fun `cache doctor separates root causes diamond shared downstream abi firewalls and reason groups`() {
        val index = GraphIndex.from(diamondSnapshot())
        // Two independent roots (:core and :other) converge on :app:assemble, while :featB is UP_TO_DATE (ABI firewall).
        val trace = traceWith(
            wallClockMs = 800L,
            succeeded = false,
            spans = listOf(
                TaskExecutionSpan(
                    ":core:compileKotlin", ":core", 1_000L, 1_300L, 300L, TaskOutcome.EXECUTED,
                    isIncremental = true,
                    executionReasons = listOf("Input property 'classpath' file core.kt has changed.")
                ),
                TaskExecutionSpan(
                    ":other:compileKotlin", ":other", 1_000L, 1_150L, 150L, TaskOutcome.EXECUTED,
                    isIncremental = false,
                    executionReasons = listOf("Value of input property 'kspConfig.logLevel' has changed for task ':other:compileKotlin'")
                ),
                TaskExecutionSpan(
                    ":featA:compileKotlin", ":featA", 1_300L, 1_600L, 300L, TaskOutcome.EXECUTED,
                    isIncremental = false,
                    executionReasons = listOf("Value of input property 'kspConfig.logLevel' has changed for task ':featA:compileKotlin'")
                ),
                TaskExecutionSpan(":featB:compileKotlin", ":featB", 1_300L, 1_305L, 5L, TaskOutcome.UP_TO_DATE),
                TaskExecutionSpan(
                    ":app:assemble", ":app", 1_600L, 1_800L, 200L, TaskOutcome.FAILED,
                    isIncremental = false,
                    executionReasons = listOf("Input property 'inputs' file featA.jar has changed."),
                    failureMessage = "Compilation failed"
                ),
                TaskExecutionSpan(
                    ":app:lint", ":app", 1_600L, 1_700L, 100L, TaskOutcome.EXECUTED,
                    executionReasons = listOf("No history is available.")
                )
            )
        )

        val report = CacheDoctorAnalyzer.analyze(trace, index)
        assertEquals(TraceJoinStatus.AVAILABLE, report.joinStatus)
        assertFalse(report.succeeded)
        assertEquals(1_050L, report.totalExecutedWorkMs)
        assertEquals(1, report.sharedDownstreamTasks) // :app:assemble reached by both :core and :other

        val rootPaths = report.rootCauses.map { it.taskPath }.toSet()
        // :app:lint is ROOT_CAUSE because ORDERING_ONLY edge to :core does not cascade misses
        assertEquals(setOf(":core:compileKotlin", ":other:compileKotlin", ":app:lint"), rootPaths)

        val coreRoot = report.rootCauses.first { it.taskPath == ":core:compileKotlin" }
        assertEquals(2, coreRoot.downstreamTaskCount) // :featA + :app:assemble
        assertEquals(1, coreRoot.exclusiveDownstreamTaskCount) // :featA
        assertEquals(1, coreRoot.sharedDownstreamTaskCount) // :app:assemble
        assertEquals(800L, coreRoot.cascadingWorkMs) // 300 + 300 + 200

        val appMiss = report.cascadingMisses.first { it.taskPath == ":app:assemble" }
        assertEquals(listOf(":core:compileKotlin", ":other:compileKotlin"), appMiss.attributedRootCauses)

        val kspGroup = report.reasonGroups.first { it.propertyKey == "kspConfig.logLevel" }
        assertEquals(ReasonKind.INPUT_PROPERTY_CHANGED, kspGroup.kind)
        assertEquals(2, kspGroup.taskCount)

        // Non-incremental compiles flagged (:other and :featA, not :core incremental)
        assertEquals(listOf(":featA:compileKotlin", ":other:compileKotlin"), report.nonIncrementalCompiles.map { it.taskPath })

        val unjoined = CacheDoctorAnalyzer.analyze(trace, null)
        assertEquals(TraceJoinStatus.UNAVAILABLE, unjoined.joinStatus)
        assertTrue(unjoined.rootCauses.isEmpty())
        assertEquals(5, unjoined.unattributedExecuted.size)
        assertEquals(CacheMissClassification.UNATTRIBUTED, unjoined.unattributedExecuted.first().classification)
        assertEquals(ReasonKind.RERUN_TASKS, ExecutionReasonParser.parse("Executed with '--rerun-tasks'.").kind)
    }

    @Test
    fun `cache doctor filters truncation lines keeps all downstream tasks aligns partial join and strips repo root`() {
        val downstreamNames = (1..14).map { ":d$it:compileKotlin" }
        val nodes = listOf(GraphNode(":root:compileKotlin", ":root", "DefaultTask", 0, downstreamNames.size)) +
            downstreamNames.mapIndexed { idx, p -> GraphNode(p, ":d${idx + 1}", "DefaultTask", 1, 0) }
        val edges = downstreamNames.map {
            GraphEdge(it, ":root:compileKotlin", EdgeType.ARTIFACT_BRIDGE, EdgeProvenance.OBSERVED, "implementation", true)
        }
        val snap = TaskGraphSnapshot(
            schemaVersion = 1,
            rootProject = "nowinandroid",
            requestedTasks = listOf(":root:compileKotlin"),
            nodes = nodes,
            edges = edges
        )
        val index = GraphIndex.from(snap)
        val spans = listOf(
            TaskExecutionSpan(
                ":root:compileKotlin", ":root", 1_000L, 1_100L, 100L, TaskOutcome.EXECUTED,
                executionReasons = listOf(
                    "Input property 'sources' file /home/dev/workspace/nowinandroid/core/data/src/Repo.kt has changed.",
                    "and more...",
                    "and 5 more..."
                )
            ),
            TaskExecutionSpan(":build-logic:compileKotlin", ":build-logic", 900L, 950L, 50L, TaskOutcome.EXECUTED),
            TaskExecutionSpan(":build-logic:jar", ":build-logic", 950L, 960L, 10L, TaskOutcome.UP_TO_DATE)
        ) + downstreamNames.mapIndexed { idx, p ->
            TaskExecutionSpan(p, ":d${idx + 1}", 1_100L + idx, 1_110L + idx, 10L, TaskOutcome.EXECUTED)
        }
        val trace = traceWith(spans = spans, wallClockMs = 250L)

        val critical = RuntimeCriticalPathAnalyzer.analyze(trace, index)
        val doctor = CacheDoctorAnalyzer.analyze(trace, index)

        assertEquals(TraceJoinStatus.PARTIAL_JOIN, critical.status)
        assertEquals(TraceJoinStatus.PARTIAL_JOIN, doctor.joinStatus)
        assertEquals(critical.unmatchedTraceTasks, doctor.unmatchedTraceTasks)
        assertEquals(2, doctor.unmatchedTraceTasks.size)
        assertEquals(listOf(":build-logic:compileKotlin"), doctor.unmatchedExecutedTasks)

        val root = doctor.rootCauses.single()
        assertEquals(14, root.downstreamTaskCount)
        assertEquals(14, root.sampleDownstreamTasks.size)
        assertEquals(
            listOf("Input property 'sources' file core/data/src/Repo.kt has changed."),
            root.executionReasons
        )
        assertTrue(doctor.reasonGroups.none { it.propertyKey.contains("more") })
        assertEquals(
            "Input property 'sources' file core/data/src/Repo.kt has changed.",
            doctor.reasonGroups.single().sampleDetail
        )
    }
}
