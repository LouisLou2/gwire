package dev.gwire.server

import com.sun.net.httpserver.HttpExchange
import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.trace.CacheDoctorAnalyzer
import dev.gwire.core.analysis.trace.RuntimeCriticalPathAnalyzer
import dev.gwire.core.trace.model.ExecutionTrace
import dev.gwire.core.trace.model.TraceCodec

/**
 * Read-only HTTP handlers for `/api/traces*`, exposing raw session traces,
 * pure `CacheDoctorAnalyzer` reports, and wall-clock `RuntimeCriticalPathAnalyzer` reports.
 */
internal class UiTraceRoutes(private val ctx: UiServerContext) {
    fun handle(exchange: HttpExchange) {
        if (!ctx.authorize(exchange, "GET")) return

        val rawPath = exchange.requestURI.rawPath ?: exchange.requestURI.path ?: ""
        if (rawPath == "/api/traces" || rawPath == "/api/traces/") {
            handleList(exchange)
            return
        }
        if (!rawPath.startsWith("/api/traces/")) {
            UiHttpSecurity.sendError(exchange, 404, "Not found")
            return
        }

        val remainder = rawPath.removePrefix("/api/traces/").trimEnd('/')
        if (remainder.isEmpty() || remainder.contains("..")) {
            UiHttpSecurity.sendError(exchange, 400, "Invalid trace id")
            return
        }

        val segments = remainder.split('/')
        val traceId = segments[0]
        if (!TraceCodec.isSafeTraceId(traceId)) {
            UiHttpSecurity.sendError(exchange, 400, "Invalid trace id format: $traceId")
            return
        }

        val trace = ctx.traceStore.load(traceId)
        if (trace == null) {
            UiHttpSecurity.sendError(exchange, 404, "Trace not found: $traceId")
            return
        }

        when (segments.size) {
            1 -> ctx.sendOkJson(exchange, trace)
            2 -> when (segments[1]) {
                "cache-doctor" -> {
                    val joinedIndex = resolveJoinedIndex(trace)
                    ctx.sendOkJson(exchange, CacheDoctorAnalyzer.analyze(trace, joinedIndex))
                }
                "critical-path" -> {
                    val joinedIndex = resolveJoinedIndex(trace)
                    ctx.sendOkJson(exchange, RuntimeCriticalPathAnalyzer.analyze(trace, joinedIndex))
                }
                else -> UiHttpSecurity.sendError(exchange, 404, "Unknown trace endpoint: /${segments[1]}")
            }
            else -> UiHttpSecurity.sendError(exchange, 404, "Unknown trace endpoint path")
        }
    }

    private fun handleList(exchange: HttpExchange) {
        val params = UiHttpSecurity.parseQueryParams(exchange.requestURI.rawQuery)
        val snapshotId = params["snapshotId"]?.takeIf { it.isNotBlank() }
        if (snapshotId != null && !UiHttpSecurity.isSafeSnapshotId(snapshotId)) {
            UiHttpSecurity.sendError(exchange, 400, "Invalid snapshotId format")
            return
        }
        val activeHash = ctx.activeState.get().payload.snapshotHash
        val entries = ctx.traceStore.list(snapshotId = snapshotId)
        ctx.sendOkJson(exchange, UiTracesPayload(activeHash, entries))
    }

    private fun resolveJoinedIndex(trace: ExecutionTrace): GraphIndex? {
        val state = ctx.activeState.get()
        val snapId = trace.metadata.snapshotId ?: return null
        if (snapId == state.payload.snapshotHash) {
            return state.index
        }
        val cached = runCatching { ctx.cacheManager.loadCachedSnapshotById(snapId) }.getOrNull()
        return cached?.let(GraphIndex::from)
    }
}
