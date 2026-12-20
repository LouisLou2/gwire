package dev.gwire.cli.commands.ops

import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.pair
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.github.ajalt.mordant.rendering.TextColors.red
import dev.gwire.cli.commands.SnapshotQueryCommand
import dev.gwire.cli.render.CliSupport
import dev.gwire.cli.render.DiffOutputFormat
import dev.gwire.cli.render.DiffRenderers
import dev.gwire.core.analysis.diff.CiDiffReportGenerator
import dev.gwire.core.analysis.diff.CiDiffThresholds
import dev.gwire.core.analysis.diff.GraphDiffer
import dev.gwire.core.analysis.diff.VariantDiffAnalyzer
import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.model.SnapshotCodec
import dev.gwire.core.model.TaskGraphSnapshot
import java.nio.file.Files

class DiffCommand : SnapshotQueryCommand(
    name = "diff",
    forHelp = "Root task for current snapshot resolution",
    snapshotHelp = "Compare against explicit snapshot JSON file"
) {
    override fun help(context: Context): String =
        "Diff two snapshots, git refs, or build variants with optional CI regression checks."

    private val baselineFile by argument(name = "baseline", help = "Baseline snapshot JSON file")
        .path(canBeDir = false)
        .optional()
    private val baseRef by option("--base-ref", help = "Extract baseline snapshot from a local git ref")
    private val variants by option("--variants", help = "Compare two variant root tasks <baseTask> <targetTask>")
        .pair()
    private val ci by option("--ci", help = "Emit deterministic PR Markdown report with noise-threshold filtering")
        .flag(default = false)
    private val format by option("--format", help = "Output format (text, json, markdown)")
        .choice(
            "text" to DiffOutputFormat.TEXT,
            "json" to DiffOutputFormat.JSON,
            "markdown" to DiffOutputFormat.MARKDOWN
        )
    private val jsonOutput by option("--json", help = "Emit JSON output")
        .flag(default = false)
    private val minEdgeDelta by option("--min-edge-delta", help = "Minimum edge delta for significant CI changes")
        .int()
    private val minModuleDelta by option("--min-module-delta", help = "Minimum module delta for significant CI changes")
        .int()
        .default(0)
    private val failOnRegression by option(
        "--fail-on-regression",
        help = "Exit with code 2 on hard architecture regressions (new module cycles or project-authored cross-module EXPLICIT_DEPENDS)"
    ).flag(default = false)
    private val failOnApiExposure by option(
        "--fail-on-api-exposure",
        help = "Also fail with exit code 2 when new api dependency exposures are introduced"
    ).flag(default = false)

    override fun run() {
        val activeModes = listOf(baselineFile != null, baseRef != null, variants != null).count { it }
        if (activeModes != 1) {
            terminal.println(
                red("Error: Provide exactly one of <baseline.json>, --base-ref <git-ref>, or --variants <baseTask> <targetTask>."),
                stderr = true
            )
            throw ProgramResult(1)
        }

        val outFormat = when {
            jsonOutput -> DiffOutputFormat.JSON
            format != null -> format!!
            ci -> DiffOutputFormat.MARKDOWN
            else -> DiffOutputFormat.TEXT
        }

        if (variants != null) {
            runVariantDiff(outFormat)
            return
        }

        val (current, _) = resolveSnapshot()
        val (baseline, baseLabel, currLabel) = loadBaselineSnapshot(current)

        if (ci || outFormat == DiffOutputFormat.MARKDOWN) {
            val thresholds = CiDiffThresholds(
                minModuleDelta = minModuleDelta,
                minEdgeDelta = minEdgeDelta ?: if (ci) 1 else 0
            )
            val report = CiDiffReportGenerator.generate(
                baseline = baseline,
                current = current,
                thresholds = thresholds,
                baselineLabel = baseLabel,
                currentLabel = currLabel
            )
            when (outFormat) {
                DiffOutputFormat.JSON -> println(CliSupport.encodeJson(report))
                DiffOutputFormat.MARKDOWN, DiffOutputFormat.TEXT -> println(report.markdown)
            }
            val hardFail = failOnRegression && report.hasRegression
            val apiFail = failOnApiExposure && report.hasApiExposureRegression
            if (hardFail || apiFail) {
                throw ProgramResult(2)
            }
            return
        }

        val diff = GraphDiffer.diff(baseline, current)
        if (outFormat == DiffOutputFormat.JSON) {
            println(CliSupport.encodeJson(diff))
        } else {
            DiffRenderers.renderGraphDiffText(terminal, diff)
        }
        if (failOnRegression || failOnApiExposure) {
            val report = CiDiffReportGenerator.generate(baseline = baseline, current = current)
            if ((failOnRegression && report.hasRegression) || (failOnApiExposure && report.hasApiExposureRegression)) {
                throw ProgramResult(2)
            }
        }
    }

    private fun loadBaselineSnapshot(current: TaskGraphSnapshot): Triple<TaskGraphSnapshot, String?, String?> {
        if (baseRef != null) {
            return try {
                val (snap, shortSha) = GitWorktreeExtractor.extractAtRef(
                    projectDir = projectDir,
                    baseRef = baseRef!!,
                    requestedTasks = current.requestedTasks,
                    projectProperties = current.collector?.flags.orEmpty(),
                    onProgress = { msg -> System.err.println(msg) }
                )
                val currSha = current.collector?.gitShortSha ?: "working-tree"
                Triple(snap, "$baseRef ($shortSha)", currSha)
            } catch (ex: Exception) {
                terminal.println(red("Error: ${ex.message}"), stderr = true)
                throw ProgramResult(1)
            }
        }

        val absBaseline = baselineFile!!.toAbsolutePath().normalize()
        if (!Files.isRegularFile(absBaseline)) {
            terminal.println(red("Error: Baseline snapshot not found: $absBaseline"), stderr = true)
            throw ProgramResult(1)
        }
        val baseline = try {
            SnapshotCodec.decode(Files.readString(absBaseline, Charsets.UTF_8))
        } catch (ex: Exception) {
            terminal.println(red("Error reading baseline snapshot: ${ex.message}"), stderr = true)
            throw ProgramResult(1)
        }
        return Triple(baseline, null, null)
    }

    private fun runVariantDiff(outFormat: DiffOutputFormat) {
        val (baseTask, targetTask) = variants!!
        val manager = SnapshotCacheManager(projectDir = projectDir)
        val baseSnap = resolveVariantSnapshot(manager, baseTask)
        val targetSnap = resolveVariantSnapshot(manager, targetTask)
        val report = VariantDiffAnalyzer.compare(baseSnap, targetSnap)

        when (outFormat) {
            DiffOutputFormat.JSON -> println(CliSupport.encodeJson(report))
            DiffOutputFormat.MARKDOWN -> println(VariantDiffAnalyzer.renderMarkdown(report))
            DiffOutputFormat.TEXT -> DiffRenderers.renderVariantDiffText(terminal, report)
        }
        if (failOnRegression && !report.isEmpty) {
            throw ProgramResult(2)
        }
    }

    private fun resolveVariantSnapshot(manager: SnapshotCacheManager, task: String): TaskGraphSnapshot {
        val hash = manager.computeConfigHash(listOf(task))
        val cachedFile = manager.cacheDir.resolve("$hash.json")
        if (!Files.isRegularFile(cachedFile)) {
            System.err.println("extracting $task...")
        }
        return try {
            manager.snapshot(requestedTasks = listOf(task)).snapshot
        } catch (ex: Exception) {
            terminal.println(red("Error extracting variant '$task': ${ex.message}"), stderr = true)
            throw ProgramResult(1)
        }
    }
}
