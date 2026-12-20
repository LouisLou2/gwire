package dev.gwire.core.analysis.diff

import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.graph.ModuleAnalyzer
import dev.gwire.core.model.TaskGraphSnapshot
import kotlinx.serialization.Serializable

@Serializable
data class VariantCouplingEntry(
    val fromModule: String,
    val toModule: String,
    val configs: List<String>
)

@Serializable
data class VariantDiffReport(
    val rootProject: String,
    val baseVariantTasks: List<String>,
    val targetVariantTasks: List<String>,
    val baseOnlyModules: List<String>,
    val targetOnlyModules: List<String>,
    val sharedModuleCount: Int,
    val baseOnlyMainCouplings: List<VariantCouplingEntry>,
    val targetOnlyMainCouplings: List<VariantCouplingEntry>,
    val baseOnlyTasks: List<String>,
    val targetOnlyTasks: List<String>,
    val sharedTaskCount: Int,
    val warnings: List<DiffWarning> = emptyList()
) {
    val isEmpty: Boolean
        get() = baseOnlyModules.isEmpty() &&
            targetOnlyModules.isEmpty() &&
            baseOnlyMainCouplings.isEmpty() &&
            targetOnlyMainCouplings.isEmpty() &&
            baseOnlyTasks.isEmpty() &&
            targetOnlyTasks.isEmpty()
}

/**
 * Pure comparator for snapshots extracted from different variant root tasks (e.g., debug vs. release),
 * highlighting exclusive modules, `MAIN`-scope couplings, and tasks across variants.
 */
object VariantDiffAnalyzer {
    fun compare(base: TaskGraphSnapshot, target: TaskGraphSnapshot): VariantDiffReport {
        val baseIndex = GraphIndex.from(base)
        val targetIndex = GraphIndex.from(target)
        val baseReport = ModuleAnalyzer.analyze(baseIndex, includeAllScopes = false)
        val targetReport = ModuleAnalyzer.analyze(targetIndex, includeAllScopes = false)

        val baseModules = baseReport.modules.mapTo(LinkedHashSet()) { it.module }
        val targetModules = targetReport.modules.mapTo(LinkedHashSet()) { it.module }

        val baseCouplings = baseReport.couplings
            .filter { it.isDirect }
            .associate { (it.fromModule to it.toModule) to VariantCouplingEntry(it.fromModule, it.toModule, it.configs.sorted()) }
        val targetCouplings = targetReport.couplings
            .filter { it.isDirect }
            .associate { (it.fromModule to it.toModule) to VariantCouplingEntry(it.fromModule, it.toModule, it.configs.sorted()) }

        val baseTasks = base.nodes.mapTo(LinkedHashSet()) { it.path }
        val targetTasks = target.nodes.mapTo(LinkedHashSet()) { it.path }

        val warnings = GraphDiffer.diff(base, target)
            .structuredWarnings
            .filter { it.kind != DiffWarningKind.REQUESTED_TASKS_MISMATCH }

        return VariantDiffReport(
            rootProject = target.rootProject,
            baseVariantTasks = base.requestedTasks,
            targetVariantTasks = target.requestedTasks,
            baseOnlyModules = (baseModules - targetModules).sorted(),
            targetOnlyModules = (targetModules - baseModules).sorted(),
            sharedModuleCount = baseModules.count { it in targetModules },
            baseOnlyMainCouplings = (baseCouplings.keys - targetCouplings.keys)
                .mapNotNull { baseCouplings[it] }
                .sortedWith(compareBy({ it.fromModule }, { it.toModule })),
            targetOnlyMainCouplings = (targetCouplings.keys - baseCouplings.keys)
                .mapNotNull { targetCouplings[it] }
                .sortedWith(compareBy({ it.fromModule }, { it.toModule })),
            baseOnlyTasks = (baseTasks - targetTasks).sorted(),
            targetOnlyTasks = (targetTasks - baseTasks).sorted(),
            sharedTaskCount = baseTasks.count { it in targetTasks },
            warnings = warnings
        )
    }

    fun renderMarkdown(report: VariantDiffReport, maxItems: Int = 25): String = buildString {
        val baseName = report.baseVariantTasks.joinToString(" ")
        val targetName = report.targetVariantTasks.joinToString(" ")
        appendLine("## gwire Variant Comparison")
        appendLine("Base: `$baseName` vs Target: `$targetName`")
        appendLine()
        report.warnings.forEach { w ->
            appendLine("> [!WARNING]")
            appendLine("> **[${w.kind.name}]** ${w.message}")
            appendLine()
        }
        if (report.isEmpty) {
            appendLine("Both variants resolve identical modules, MAIN couplings, and tasks.")
            return@buildString
        }
        appendLine("| Scope | Base Only | Target Only | Shared |")
        appendLine("| :--- | :---: | :---: | :---: |")
        appendLine("| Modules | ${report.baseOnlyModules.size} | ${report.targetOnlyModules.size} | ${report.sharedModuleCount} |")
        appendLine("| MAIN Couplings | ${report.baseOnlyMainCouplings.size} | ${report.targetOnlyMainCouplings.size} | — |")
        appendLine("| Tasks | ${report.baseOnlyTasks.size} | ${report.targetOnlyTasks.size} | ${report.sharedTaskCount} |")
        appendLine()
        appendBounded("Exclusive to Base Modules (`$baseName`)", report.baseOnlyModules, maxItems)
        appendBounded("Exclusive to Target Modules (`$targetName`)", report.targetOnlyModules, maxItems)
        appendBounded(
            "Exclusive to Base MAIN Couplings",
            report.baseOnlyMainCouplings.map { "${it.fromModule} -> ${it.toModule} (${it.configs.joinToString(", ")})" },
            maxItems
        )
        appendBounded(
            "Exclusive to Target MAIN Couplings",
            report.targetOnlyMainCouplings.map { "${it.fromModule} -> ${it.toModule} (${it.configs.joinToString(", ")})" },
            maxItems
        )
    }.trimEnd()

    private fun StringBuilder.appendBounded(title: String, items: List<String>, maxItems: Int) {
        if (items.isEmpty()) return
        appendLine("### $title (${items.size})")
        items.take(maxItems).forEach { appendLine("- `$it`") }
        if (items.size > maxItems) appendLine("- *... and ${items.size - maxItems} more*")
        appendLine()
    }
}
