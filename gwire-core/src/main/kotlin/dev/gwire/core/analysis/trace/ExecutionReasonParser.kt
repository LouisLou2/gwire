package dev.gwire.core.analysis.trace

import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.trace.model.TaskExecutionSpan
import dev.gwire.core.trace.model.TaskOutcome
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ReasonKind {
    @SerialName("INPUT_PROPERTY_CHANGED")
    INPUT_PROPERTY_CHANGED,

    @SerialName("INPUT_FILE_CHANGED")
    INPUT_FILE_CHANGED,

    @SerialName("OUTPUT_CHANGED")
    OUTPUT_CHANGED,

    @SerialName("RERUN_TASKS")
    RERUN_TASKS,

    @SerialName("NO_HISTORY")
    NO_HISTORY,

    @SerialName("NOT_CACHEABLE")
    NOT_CACHEABLE,

    @SerialName("IMPLEMENTATION_CHANGED")
    IMPLEMENTATION_CHANGED,

    @SerialName("OTHER")
    OTHER
}

data class ParsedReason(
    val kind: ReasonKind,
    val propertyKey: String,
    val detail: String
)

/**
 * Normalizes verbatim `TaskExecutionResult.getExecutionReasons()` lines into structured categories
 * and extracts non-incremental compile diagnostics cleanly without log scraping.
 */
object ExecutionReasonParser {
    private val PROP_CHANGED_REGEX = Regex("""Value of input property '([^']+)' has changed.*""")
    private val INPUT_FILE_REGEX = Regex("""Input property '([^']+)' file .+ has (?:been )?(?:changed|added|removed)\.?""")
    private val OUTPUT_CHANGED_REGEX = Regex("""Output property '([^']+)' .+""")
    private val COMPILE_TASK_REGEX = Regex(""":(compile.*|ksp.*|kapt.*|javac.*)$""", RegexOption.IGNORE_CASE)
    private val TRUNCATION_LINE_REGEX = Regex("""^(?:\.{3}|and\s+(?:\d+\s+)?more\.{0,3})$""", RegexOption.IGNORE_CASE)

    fun isTruncationLine(rawReason: String): Boolean =
        TRUNCATION_LINE_REGEX.matches(rawReason.trim())

    fun stripRepoRootPrefix(rawText: String, rootProject: String?): String {
        val rootName = rootProject
            ?.trim()
            ?.replace('\\', '/')
            ?.trimEnd('/')
            ?.substringAfterLast('/')
            .orEmpty()
        if (rootName.isEmpty()) return rawText
        val pattern = Regex("""(?:[A-Za-z]:\\[^\s'"]*|/[^\s'"]*)/${Regex.escape(rootName)}[/\\]""")
        return pattern.replace(rawText, "")
    }

    fun cleanReasons(reasons: List<String>, rootProject: String? = null): List<String> =
        reasons.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !isTruncationLine(it) }
            .map { stripRepoRootPrefix(it, rootProject) }
            .toList()

    fun parse(rawReason: String, rootProject: String? = null): ParsedReason {
        val text = stripRepoRootPrefix(rawReason.trim(), rootProject)
        PROP_CHANGED_REGEX.matchEntire(text)?.let { match ->
            return ParsedReason(ReasonKind.INPUT_PROPERTY_CHANGED, match.groupValues[1], text)
        }
        INPUT_FILE_REGEX.matchEntire(text)?.let { match ->
            return ParsedReason(ReasonKind.INPUT_FILE_CHANGED, match.groupValues[1], text)
        }
        OUTPUT_CHANGED_REGEX.matchEntire(text)?.let { match ->
            return ParsedReason(ReasonKind.OUTPUT_CHANGED, match.groupValues[1], text)
        }
        return when {
            text.contains("--rerun-tasks") -> ParsedReason(ReasonKind.RERUN_TASKS, "--rerun-tasks", text)
            text.contains("No history is available", ignoreCase = true) ->
                ParsedReason(ReasonKind.NO_HISTORY, "no-history", text)
            text.contains("Caching has been disabled", ignoreCase = true) ||
                text.contains("not cacheable", ignoreCase = true) ->
                ParsedReason(ReasonKind.NOT_CACHEABLE, "caching-disabled", text)
            text.contains("Implementation of task", ignoreCase = true) ||
                text.contains("Additional action", ignoreCase = true) ->
                ParsedReason(ReasonKind.IMPLEMENTATION_CHANGED, "implementation", text)
            else -> ParsedReason(ReasonKind.OTHER, text.take(80), text)
        }
    }

    internal fun groupReasons(
        spans: Collection<TaskExecutionSpan>,
        rootProject: String? = null
    ): List<ReasonGroupSummary> {
        data class Acc(var count: Int = 0, var workMs: Long = 0L, val tasks: MutableList<String> = ArrayList(), var detail: String = "")
        val byKey = LinkedHashMap<Pair<ReasonKind, String>, Acc>()
        spans.forEach { span ->
            val dur = span.durationMs.coerceAtLeast(0L)
            val seenForTask = HashSet<Pair<ReasonKind, String>>()
            for (cleaned in cleanReasons(span.executionReasons, rootProject)) {
                val parsed = parse(cleaned, rootProject)
                val key = parsed.kind to parsed.propertyKey
                if (!seenForTask.add(key)) continue
                val acc = byKey.getOrPut(key) { Acc(detail = parsed.detail) }
                acc.count++
                acc.workMs += dur
                acc.tasks.add(span.taskPath)
            }
        }
        return byKey.entries.map { (key, acc) ->
            ReasonGroupSummary(
                kind = key.first,
                propertyKey = key.second,
                taskCount = acc.count,
                totalWorkMs = acc.workMs,
                sampleTasks = acc.tasks.sorted(),
                sampleDetail = acc.detail
            )
        }.sortedWith(compareByDescending<ReasonGroupSummary> { it.taskCount }.thenByDescending { it.totalWorkMs })
    }

    internal fun findNonIncrementalCompiles(
        spans: Collection<TaskExecutionSpan>,
        rootSet: Set<String>,
        index: GraphIndex?,
        rootProject: String? = null
    ): List<NonIncrementalCompile> {
        val result = ArrayList<NonIncrementalCompile>()
        spans.forEach { span ->
            if (span.outcome != TaskOutcome.EXECUTED || span.isIncremental) return@forEach
            val taskType = index?.nodeByPath?.get(span.taskPath)?.taskType
            val isCompile = COMPILE_TASK_REGEX.containsMatchIn(span.taskPath) ||
                (taskType != null && (taskType.contains("Compile") || taskType.contains("Ksp") || taskType.contains("Kapt")))
            if (!isCompile) return@forEach
            val cls = when {
                index == null || span.taskPath !in index.nodeByPath -> CacheMissClassification.UNATTRIBUTED
                span.taskPath in rootSet -> CacheMissClassification.ROOT_CAUSE
                else -> CacheMissClassification.CASCADING_MISS
            }
            result.add(
                NonIncrementalCompile(
                    taskPath = span.taskPath,
                    modulePath = span.modulePath,
                    taskType = taskType,
                    durationMs = span.durationMs,
                    classification = cls,
                    executionReasons = cleanReasons(span.executionReasons, rootProject)
                )
            )
        }
        return result.sortedWith(compareByDescending<NonIncrementalCompile> { it.durationMs }.thenBy { it.taskPath })
    }
}
