package dev.gwire.mcp

import dev.gwire.core.analysis.diff.CiDiffReportGenerator
import dev.gwire.core.analysis.diff.CiDiffThresholds
import dev.gwire.core.analysis.diff.VariantDiffAnalyzer
import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.graph.HotspotAnalyzer
import dev.gwire.core.analysis.graph.ModuleAnalyzer
import dev.gwire.core.analysis.graph.NodeExplainer
import dev.gwire.core.analysis.health.HealthAnalyzer
import dev.gwire.core.analysis.query.BlastGranularity
import dev.gwire.core.analysis.query.BlastRadiusAnalyzer
import dev.gwire.core.analysis.query.PathFinder
import dev.gwire.core.analysis.trace.CacheDoctorAnalyzer
import dev.gwire.core.analysis.trace.RuntimeCriticalPathAnalyzer
import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.locator.SourceLocator
import dev.gwire.core.model.SnapshotCodec
import dev.gwire.core.model.SnapshotNotFoundException
import dev.gwire.core.trace.model.ExecutionTrace
import dev.gwire.core.trace.model.TraceCodec
import dev.gwire.core.trace.store.TraceStore
import kotlinx.serialization.json.JsonObject
import java.nio.file.Files
import java.nio.file.Path

/**
 * Dispatches MCP `tools/call` invocations directly to `gwire-core` pure analyzers using cached snapshots.
 */
class McpToolDispatcher(
    projectDir: Path,
    private val snapshotFile: Path? = null,
    private val forRoot: String? = null
) {
    private val projectDir: Path = projectDir.toAbsolutePath().normalize()
    private val cacheManager = SnapshotCacheManager(projectDir = this.projectDir)
    private val traceStore = TraceStore(cacheManager)
    private var cachedKey: String? = null
    private var cachedIndex: GraphIndex? = null

    private fun activeIndex(requestedSnapshotId: String? = null, requestedForRoot: String? = null): GraphIndex {
        if (requestedSnapshotId != null) {
            val snap = cacheManager.loadCachedSnapshotById(requestedSnapshotId)
                ?: throw SnapshotNotFoundException(missingSnapshotMessage("snapshotId '$requestedSnapshotId' not found"))
            return GraphIndex.from(snap)
        }
        if (requestedForRoot == null && snapshotFile != null) {
            val abs = snapshotFile.toAbsolutePath().normalize()
            val mtime = Files.getLastModifiedTime(abs).toMillis()
            return loadCached("file:$abs:$mtime") { GraphIndex.from(SnapshotCodec.decode(Files.readString(abs, Charsets.UTF_8))) }
        }

        val targetRoot = requestedForRoot ?: forRoot
        if (targetRoot != null) {
            val cachedMatch = cacheManager.listCachedSnapshots()
                .firstOrNull { targetRoot in it.requestedTasks }
            if (cachedMatch != null) {
                val snap = cacheManager.loadCachedSnapshotById(cachedMatch.id)
                if (snap != null) return loadCached("cache:${cachedMatch.id}") { GraphIndex.from(snap) }
            }
            throw SnapshotNotFoundException(missingSnapshotMessage("no cached snapshot matches root '$targetRoot'"))
        }

        val resolution = try {
            cacheManager.resolveForQuery(forRootTask = null)
        } catch (_: SnapshotNotFoundException) {
            throw SnapshotNotFoundException(missingSnapshotMessage("no cached snapshot found"))
        }
        return loadCached("cache:${resolution.configHash}") { GraphIndex.from(resolution.snapshot) }
    }

    private fun missingSnapshotMessage(reason: String): String {
        val existing = cacheManager.listCachedSnapshots()
        return if (existing.isEmpty()) {
            "No snapshot cached ($reason). Run 'gwire snapshot -p $projectDir' to list candidate tasks, " +
                "or e.g. 'gwire snapshot :app:assembleDebug -p $projectDir' / 'gwire snapshot assemble -p $projectDir'."
        } else {
            val roots = existing.flatMap { it.requestedTasks }.distinct().take(5).joinToString(", ")
            "Snapshot unavailable ($reason). Cached snapshots exist for [$roots]. " +
                "Call 'gwire_list_snapshots' to choose one, or run 'gwire snapshot <task> -p $projectDir'."
        }
    }

    private fun loadCached(key: String, loader: () -> GraphIndex): GraphIndex {
        if (key == cachedKey && cachedIndex != null) return cachedIndex!!
        return loader().also {
            cachedKey = key
            cachedIndex = it
        }
    }

    private fun activeIndexOrNull(): GraphIndex? = runCatching { activeIndex() }.getOrNull()

    fun callTool(rawName: String, args: JsonObject): JsonObject {
        val tool = McpToolName.fromWireName(rawName)
            ?: throw McpInvalidParamsException("Unknown tool '$rawName'.")

        when (tool) {
            McpToolName.GWIRE_LIST_SNAPSHOTS -> {
                val limit = McpToolRegistry.optionalBoundedInt(args, "limit")
                return McpDiscoveryPayloads.buildSnapshotsPayload(cacheManager.listCachedSnapshots(), limit)
            }
            McpToolName.GWIRE_LIST_TRACES -> {
                val snapshotId = McpToolRegistry.optionalString(args, "snapshotId")
                val limit = McpToolRegistry.optionalBoundedInt(args, "limit")
                return McpDiscoveryPayloads.buildTracesPayload(traceStore.list(snapshotId = snapshotId, limit = limit), limit)
            }
            McpToolName.GWIRE_TRACE_SUMMARY -> return handleTraceSummary(args)
            McpToolName.GWIRE_CACHE_DOCTOR -> return handleCacheDoctor(args)
            else -> Unit
        }

        val index = activeIndex(
            requestedSnapshotId = McpToolRegistry.optionalString(args, "snapshotId"),
            requestedForRoot = McpToolRegistry.optionalString(args, "forRoot")
        )
        val limit = McpToolRegistry.optionalBoundedInt(args, "limit")

        return when (tool) {
            McpToolName.GWIRE_HOTSPOTS -> {
                val includeAnchors = McpToolRegistry.optionalBoolean(args, "includeAnchors", false)
                McpDiscoveryPayloads.buildHotspotsPayload(
                    HotspotAnalyzer.analyze(index, top = limit, includeLifecycleAnchors = includeAnchors),
                    limit
                )
            }
            McpToolName.GWIRE_MODULES -> {
                val namespace = McpToolRegistry.optionalString(args, "namespace")
                val includeAllScopes = McpToolRegistry.optionalBoolean(args, "includeAllScopes", false)
                McpGraphPayloads.buildModulesPayload(ModuleAnalyzer.analyze(index, includeAllScopes), namespace, limit)
            }
            McpToolName.GWIRE_WHY -> {
                val target = McpToolRegistry.requireString(args, "target")
                val from = McpToolRegistry.optionalString(args, "from")
                val all = McpToolRegistry.optionalBoolean(args, "all", false)
                val maxPaths = McpToolRegistry.optionalBoundedInt(args, "maxPaths", default = 5, max = 20)
                McpGraphPayloads.buildWhyPayload(PathFinder.findPathBetween(index, from, target, all, maxPaths), McpToolRegistry.DEFAULT_LIMIT)
            }
            McpToolName.GWIRE_BLAST_RADIUS -> {
                val target = McpToolRegistry.requireString(args, "target")
                val granularity = when (val g = McpToolRegistry.optionalString(args, "granularity")) {
                    null -> null
                    "module" -> BlastGranularity.MODULE
                    "task" -> BlastGranularity.TASK
                    else -> throw McpInvalidParamsException("Invalid granularity '$g'; expected 'module' or 'task'.")
                }
                McpGraphPayloads.buildBlastPayload(BlastRadiusAnalyzer.analyze(index, target, granularity), limit)
            }
            McpToolName.GWIRE_EXPLAIN -> {
                val target = McpToolRegistry.requireString(args, "target")
                val latestTrace = traceStore.latest()
                val liveSpan = latestTrace?.tasks?.find { it.taskPath == target }
                McpExplainPayloads.buildExplainPayload(
                    index = index,
                    target = target,
                    taskExplanation = NodeExplainer.explain(index, target),
                    limit = limit,
                    liveSpan = liveSpan,
                    liveTraceId = if (liveSpan != null) latestTrace.metadata.traceId else null
                )
            }
            McpToolName.GWIRE_SOURCE_LOCATION -> {
                val fromModule = McpToolRegistry.requireString(args, "fromModule")
                val toModule = McpToolRegistry.requireString(args, "toModule")
                val plugins = index.snapshot.modulePlugins[fromModule].orEmpty()
                McpExplainPayloads.buildSourceLocationPayload(SourceLocator.locate(projectDir, fromModule, toModule, plugins), McpToolRegistry.DEFAULT_LIMIT)
            }
            McpToolName.GWIRE_HEALTH -> {
                val includeAllScopes = McpToolRegistry.optionalBoolean(args, "includeAllScopes", false)
                val includeLayerObs = McpToolRegistry.optionalBoolean(args, "includeLayerObservations", false)
                val report = HealthAnalyzer.analyze(index, includeAllScopes, includeLayerObs)
                McpHealthDiffPayloads.buildHealthPayload(report, index.snapshot, limit)
            }
            McpToolName.GWIRE_DIFF -> handleDiff(index, args, limit)
            McpToolName.GWIRE_LIST_SNAPSHOTS,
            McpToolName.GWIRE_LIST_TRACES,
            McpToolName.GWIRE_TRACE_SUMMARY,
            McpToolName.GWIRE_CACHE_DOCTOR -> error("Tool already handled: $tool")
        }
    }

    private fun resolveTraceAndJoinedIndex(args: JsonObject): Pair<ExecutionTrace, GraphIndex?>? {
        val requestedId = McpToolRegistry.optionalString(args, "traceId")
        val trace = if (requestedId != null) {
            if (!TraceCodec.isSafeTraceId(requestedId)) throw McpInvalidParamsException("Invalid traceId '$requestedId'.")
            traceStore.load(requestedId)
        } else {
            traceStore.latest()
        } ?: return null

        val snapId = trace.metadata.snapshotId
        val joined = when {
            snapId != null -> runCatching { cacheManager.loadCachedSnapshotById(snapId) }.getOrNull()?.let(GraphIndex::from)
            else -> activeIndexOrNull()?.takeIf { it.snapshot.requestedTasks.sorted() == trace.metadata.requestedTasks.sorted() }
        }
        return trace to joined
    }

    private fun handleTraceSummary(args: JsonObject): JsonObject {
        val limit = McpToolRegistry.optionalBoundedInt(args, "limit")
        val (trace, joined) = resolveTraceAndJoinedIndex(args) ?: return McpTracePayloads.unavailableNoTracePayload()
        return McpTracePayloads.buildTraceSummaryPayload(trace, RuntimeCriticalPathAnalyzer.analyze(trace, joined), limit)
    }

    private fun handleCacheDoctor(args: JsonObject): JsonObject {
        val limit = McpToolRegistry.optionalBoundedInt(args, "limit")
        val (trace, joined) = resolveTraceAndJoinedIndex(args) ?: return McpTracePayloads.unavailableNoTracePayload()
        return McpTracePayloads.buildCacheDoctorPayload(CacheDoctorAnalyzer.analyze(trace, joined), limit)
    }

    private fun handleDiff(currentIndex: GraphIndex, args: JsonObject, limit: Int): JsonObject {
        val baselineId = McpToolRegistry.optionalString(args, "baselineSnapshotId")
        val baseVariant = McpToolRegistry.optionalString(args, "baseVariant")
        val targetVariant = McpToolRegistry.optionalString(args, "targetVariant")

        if (baseVariant != null || targetVariant != null) {
            if (baseVariant == null || targetVariant == null) {
                throw McpInvalidParamsException("Both 'baseVariant' and 'targetVariant' are required for variant diff.")
            }
            val baseSnap = activeIndex(requestedForRoot = baseVariant).snapshot
            val targetSnap = activeIndex(requestedForRoot = targetVariant).snapshot
            return McpHealthDiffPayloads.buildVariantDiffPayload(VariantDiffAnalyzer.compare(baseSnap, targetSnap), limit)
        }

        if (baselineId != null) {
            val baselineSnap = cacheManager.loadCachedSnapshotById(baselineId)
                ?: throw McpInvalidParamsException("Baseline snapshot '$baselineId' not found in cache.")
            val report = CiDiffReportGenerator.generate(
                baseline = baselineSnap,
                current = currentIndex.snapshot,
                thresholds = CiDiffThresholds(minEdgeDelta = 0, maxCascadingEntries = limit, maxCouplingRows = limit)
            )
            return McpHealthDiffPayloads.buildDiffPayload(report, limit)
        }

        throw McpInvalidParamsException("Provide 'baselineSnapshotId' or both 'baseVariant' and 'targetVariant'.")
    }
}
