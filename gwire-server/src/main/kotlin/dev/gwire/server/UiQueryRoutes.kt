package dev.gwire.server

import com.sun.net.httpserver.HttpExchange
import dev.gwire.core.analysis.diff.GraphDiffer
import dev.gwire.core.analysis.graph.NodeExplainer
import dev.gwire.core.analysis.health.HealthAnalyzer
import dev.gwire.core.analysis.query.BlastGranularity
import dev.gwire.core.analysis.query.BlastRadiusAnalyzer
import dev.gwire.core.analysis.query.PathFinder
import dev.gwire.core.locator.SourceLocator

/**
 * Read-only analysis and diff HTTP handlers delegating directly to pure `gwire-core` analyzers.
 */
internal class UiQueryRoutes(private val ctx: UiServerContext) {
    fun handleWhy(exchange: HttpExchange) {
        if (!ctx.authorize(exchange, "GET")) return
        val params = UiHttpSecurity.parseQueryParams(exchange.requestURI.rawQuery)
        val task = ctx.requireParam(exchange, params, "task") ?: return
        val all = params["all"].equals("true", ignoreCase = true)
        ctx.sendOkJson(exchange, PathFinder.findPaths(ctx.activeState.get().index, task, all, 5))
    }

    fun handlePath(exchange: HttpExchange) {
        if (!ctx.authorize(exchange, "GET")) return
        val params = UiHttpSecurity.parseQueryParams(exchange.requestURI.rawQuery)
        val to = ctx.requireParam(exchange, params, "to") ?: return
        val from = params["from"]?.takeIf { it.isNotBlank() }
        val all = params["all"].equals("true", ignoreCase = true)
        ctx.sendOkJson(
            exchange,
            PathFinder.findPathBetween(ctx.activeState.get().index, from = from, to = to, all = all, maxPaths = 5)
        )
    }

    fun handleBlastRadius(exchange: HttpExchange) {
        if (!ctx.authorize(exchange, "GET")) return
        val params = UiHttpSecurity.parseQueryParams(exchange.requestURI.rawQuery)
        val target = ctx.requireParam(exchange, params, "target") ?: return
        val granularity = when (val raw = params["granularity"]?.lowercase()) {
            null, "" -> null
            "task" -> BlastGranularity.TASK
            "module" -> BlastGranularity.MODULE
            else -> return UiHttpSecurity.sendError(exchange, 400, "Invalid granularity: $raw")
        }
        ctx.sendOkJson(exchange, BlastRadiusAnalyzer.analyze(ctx.activeState.get().index, target, granularity))
    }

    fun handleExplain(exchange: HttpExchange) {
        if (!ctx.authorize(exchange, "GET")) return
        val params = UiHttpSecurity.parseQueryParams(exchange.requestURI.rawQuery)
        val task = ctx.requireParam(exchange, params, "task") ?: return
        ctx.sendOkJson(exchange, NodeExplainer.explain(ctx.activeState.get().index, task))
    }

    fun handleSourceLocation(exchange: HttpExchange) {
        if (!ctx.authorize(exchange, "GET")) return
        val params = UiHttpSecurity.parseQueryParams(exchange.requestURI.rawQuery)
        val fromModule = ctx.requireParam(exchange, params, "fromModule") ?: return
        val toModule = ctx.requireParam(exchange, params, "toModule") ?: return
        val plugins = ctx.activeState.get().index.snapshot.modulePlugins[fromModule].orEmpty()
        val result = SourceLocator.locate(ctx.cacheManager.projectDir, fromModule, toModule, plugins)
        ctx.sendOkJson(exchange, result)
    }

    fun handleHealth(exchange: HttpExchange) {
        if (!ctx.authorize(exchange, "GET")) return
        val params = UiHttpSecurity.parseQueryParams(exchange.requestURI.rawQuery)
        val includeAllScopes = params["includeAllScopes"].equals("true", ignoreCase = true)
        val includeLayerObservations = params["includeLayerObservations"].equals("true", ignoreCase = true)
        val state = ctx.activeState.get()
        val report = if (!includeAllScopes && !includeLayerObservations) {
            state.health
        } else {
            HealthAnalyzer.analyze(
                index = state.index,
                includeAllScopes = includeAllScopes,
                includeLayerObservations = includeLayerObservations
            )
        }
        ctx.sendOkJson(exchange, report)
    }

    fun handleDiff(exchange: HttpExchange) {
        if (!ctx.authorize(exchange)) return
        val baselineId = when (exchange.requestMethod.uppercase()) {
            "GET" -> {
                val params = UiHttpSecurity.parseQueryParams(exchange.requestURI.rawQuery)
                ctx.requireParam(exchange, params, "baseline") ?: return
            }
            "POST" -> {
                val body = ctx.readLimitedBody(exchange) ?: return
                ctx.extractRequiredJsonField(exchange, body, "baseline") ?: return
            }
            else -> return UiHttpSecurity.sendError(exchange, 405, "Method not allowed; expected GET or POST")
        }

        val baseline = try {
            ctx.cacheManager.loadCachedSnapshotById(baselineId)
        } catch (ex: Exception) {
            return UiHttpSecurity.sendError(exchange, 400, "Failed to read baseline '$baselineId': ${ex.message}")
        } ?: return UiHttpSecurity.sendError(exchange, 404, "Baseline snapshot not found: $baselineId")

        val diff = GraphDiffer.diff(baseline, ctx.activeState.get().index.snapshot)
        ctx.sendOkJson(exchange, diff)
    }
}
