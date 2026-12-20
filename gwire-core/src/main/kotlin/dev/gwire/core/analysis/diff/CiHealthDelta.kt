package dev.gwire.core.analysis.diff

import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.health.HealthAnalyzer
import dev.gwire.core.analysis.health.WiringOrigin
import dev.gwire.core.model.GraphEdge
import kotlinx.serialization.Serializable

@Serializable
data class CiHealthDelta(
    val addedModuleCycles: List<String> = emptyList(),
    val removedModuleCycles: List<String> = emptyList(),
    val addedProjectAuthoredExplicitDepends: List<String> = emptyList(),
    val removedProjectAuthoredExplicitDepends: List<String> = emptyList(),
    val addedApiExposures: List<String> = emptyList(),
    val removedApiExposures: List<String> = emptyList(),
    val extraDuringGraphCalcDelta: Int? = null
) {
    val hasHardRegression: Boolean
        get() = addedModuleCycles.isNotEmpty() || addedProjectAuthoredExplicitDepends.isNotEmpty()

    val hasApiExposureRegression: Boolean
        get() = addedApiExposures.isNotEmpty()
}

internal object CiHealthDeltaComputer {
    fun compute(baseIndex: GraphIndex, currIndex: GraphIndex): CiHealthDelta {
        val baseHealth = HealthAnalyzer.analyze(baseIndex, includeAllScopes = false, includeLayerObservations = false)
        val currHealth = HealthAnalyzer.analyze(currIndex, includeAllScopes = false, includeLayerObservations = false)

        val baseCycles = baseHealth.moduleCycles.mapTo(LinkedHashSet()) { it.joinToString(" -> ") }
        val currCycles = currHealth.moduleCycles.mapTo(LinkedHashSet()) { it.joinToString(" -> ") }

        val baseProjectExplicit = baseHealth.explicitDependsSummary.entries
            .filter { it.origin == WiringOrigin.PROJECT_AUTHORED }
            .mapTo(LinkedHashSet()) { "${it.step.edge.from} -> ${it.step.edge.to}" }
        val currProjectExplicit = currHealth.explicitDependsSummary.entries
            .filter { it.origin == WiringOrigin.PROJECT_AUTHORED }
            .mapTo(LinkedHashSet()) { "${it.step.edge.from} -> ${it.step.edge.to}" }

        val baseApi = baseHealth.apiExposures
            .mapTo(LinkedHashSet()) { "${it.fromModule} -> ${it.toModule} (${it.apiConfigs.sorted().joinToString(", ")})" }
        val currApi = currHealth.apiExposures
            .mapTo(LinkedHashSet()) { "${it.fromModule} -> ${it.toModule} (${it.apiConfigs.sorted().joinToString(", ")})" }

        val baseCa = baseHealth.configurationAvoidance
        val currCa = currHealth.configurationAvoidance
        val extraDelta = if (baseCa != null && currCa != null) {
            currCa.extraDuringGraphCalc - baseCa.extraDuringGraphCalc
        } else {
            null
        }

        return CiHealthDelta(
            addedModuleCycles = (currCycles - baseCycles).sorted(),
            removedModuleCycles = (baseCycles - currCycles).sorted(),
            addedProjectAuthoredExplicitDepends = (currProjectExplicit - baseProjectExplicit).sorted(),
            removedProjectAuthoredExplicitDepends = (baseProjectExplicit - currProjectExplicit).sorted(),
            addedApiExposures = (currApi - baseApi).sorted(),
            removedApiExposures = (baseApi - currApi).sorted(),
            extraDuringGraphCalcDelta = extraDelta
        )
    }

    fun renderMarkdown(
        baseLabel: String,
        currLabel: String,
        diff: GraphDiff,
        addedModules: List<String>,
        removedModules: List<String>,
        modifiedModules: List<String>,
        addedCouplings: List<String>,
        removedCouplings: List<String>,
        healthDelta: CiHealthDelta,
        blastDeltas: List<BlastModuleDelta>,
        totalBlastDeltas: Int,
        cascading: List<GraphEdge>,
        totalCascading: Int,
        thresholds: CiDiffThresholds,
        hasSignificantChanges: Boolean
    ): String = buildString {
        appendLine("## gwire Dependency Graph Diff")
        appendLine("Comparing `$baseLabel` -> `$currLabel`")
        appendLine()
        diff.structuredWarnings.forEach { w ->
            appendLine("> [!WARNING]")
            appendLine("> **[${w.kind.name}]** ${w.message}")
            appendLine()
        }
        val hasHealthAlert = healthDelta.hasHardRegression || healthDelta.hasApiExposureRegression
        if ((diff.isEmpty || !hasSignificantChanges) && !hasHealthAlert) {
            appendLine(
                if (diff.isEmpty) "No structural differences detected."
                else "Changes below configured noise threshold (`minModuleDelta=${thresholds.minModuleDelta}`, `minEdgeDelta=${thresholds.minEdgeDelta}`)."
            )
            return@buildString
        }
        appendLine("| Metric | Added | Removed | Modified / Pairs |")
        appendLine("| :--- | :---: | :---: | :---: |")
        appendLine("| Modules | +${addedModules.size} | -${removedModules.size} | ~${modifiedModules.size} |")
        appendLine("| Tasks | +${diff.addedNodes.size} | -${diff.removedNodes.size} | — |")
        appendLine("| Task Edges | +${diff.addedEdges.size} | -${diff.removedEdges.size} | — |")
        appendLine("| Module Couplings | +${addedCouplings.size} | -${removedCouplings.size} | — |")
        appendLine()
        appendHealthDelta(this, healthDelta, thresholds.maxCouplingRows)
        appendBoundedList(this, "Added Module Couplings", addedCouplings, thresholds.maxCouplingRows)
        appendBoundedList(this, "Removed Module Couplings", removedCouplings, thresholds.maxCouplingRows)
        if (blastDeltas.isNotEmpty()) {
            appendLine("### Blast Radius Delta (showing ${blastDeltas.size} of $totalBlastDeltas)")
            appendLine("| Module | Impacted Modules | Impacted Tasks |")
            appendLine("| :--- | :---: | :---: |")
            blastDeltas.forEach { d ->
                appendLine("| `${d.module}` | ${d.baselineImpactedModules} -> ${d.currentImpactedModules} (${signedDelta(d.moduleDelta)}) | ${d.baselineImpactedTasks} -> ${d.currentImpactedTasks} (${signedDelta(d.taskDelta)}) |")
            }
            appendLine()
        }
        if (totalCascading > 0) {
            appendLine("### Cascading Entry Edges (showing ${cascading.size} of $totalCascading)")
            cascading.forEach { e ->
                val cfg = e.configName?.let { " ($it)" }.orEmpty()
                appendLine("- `${e.from}` -> `${e.to}` `[${e.provenance.name}]` `${e.type.name}`$cfg")
            }
        }
    }.trimEnd()

    private fun appendHealthDelta(sb: StringBuilder, hd: CiHealthDelta, maxItems: Int) {
        val anyChange = hd.addedModuleCycles.isNotEmpty() ||
            hd.removedModuleCycles.isNotEmpty() ||
            hd.addedProjectAuthoredExplicitDepends.isNotEmpty() ||
            hd.removedProjectAuthoredExplicitDepends.isNotEmpty() ||
            hd.addedApiExposures.isNotEmpty() ||
            hd.removedApiExposures.isNotEmpty() ||
            (hd.extraDuringGraphCalcDelta != null && hd.extraDuringGraphCalcDelta != 0)
        if (!anyChange) return

        sb.appendLine("### Health Delta")
        if (hd.hasHardRegression) {
            sb.appendLine("> [!CAUTION]")
            sb.appendLine("> Hard architecture regression detected (new cycle or project-authored cross-module `EXPLICIT_DEPENDS`).")
            sb.appendLine()
        } else if (hd.hasApiExposureRegression) {
            sb.appendLine("> [!WARNING]")
            sb.appendLine("> New `api` dependency exposure introduced (advisory; use `--fail-on-api-exposure` to fail CI).")
            sb.appendLine()
        }
        appendBoundedBullets(sb, "New Module Cycles", hd.addedModuleCycles, maxItems)
        appendBoundedBullets(sb, "Resolved Module Cycles", hd.removedModuleCycles, maxItems)
        appendBoundedBullets(sb, "New Project-Authored Cross-Module EXPLICIT_DEPENDS", hd.addedProjectAuthoredExplicitDepends, maxItems)
        appendBoundedBullets(sb, "Removed Project-Authored Cross-Module EXPLICIT_DEPENDS", hd.removedProjectAuthoredExplicitDepends, maxItems)
        appendBoundedBullets(sb, "New `api` Exposures", hd.addedApiExposures, maxItems)
        appendBoundedBullets(sb, "Removed `api` Exposures", hd.removedApiExposures, maxItems)
        hd.extraDuringGraphCalcDelta?.takeIf { it != 0 }?.let { delta ->
            sb.appendLine("- Configuration avoidance `extraDuringGraphCalc`: **${signedDelta(delta)}**")
        }
        sb.appendLine()
    }

    private fun appendBoundedBullets(sb: StringBuilder, title: String, items: List<String>, maxItems: Int) {
        if (items.isEmpty()) return
        sb.appendLine("**$title (${items.size})**")
        items.take(maxItems).forEach { sb.appendLine("- `$it`") }
        if (items.size > maxItems) sb.appendLine("- *... and ${items.size - maxItems} more*")
    }

    private fun appendBoundedList(sb: StringBuilder, title: String, items: List<String>, maxItems: Int) {
        if (items.isEmpty()) return
        sb.appendLine("### $title (${items.size})")
        items.take(maxItems).forEach { sb.appendLine("- `$it`") }
        if (items.size > maxItems) sb.appendLine("- *... and ${items.size - maxItems} more*")
        sb.appendLine()
    }

    private fun signedDelta(value: Int): String = if (value > 0) "+$value" else value.toString()
}
