package dev.gwire.server

import com.sun.net.httpserver.HttpExchange

/**
 * HTTP handlers for snapshot management, refresh lifecycle, status polling, and UI preferences.
 */
internal class UiAdminRoutes(private val ctx: UiServerContext) {
    fun handleSnapshot(exchange: HttpExchange) {
        if (!ctx.authorize(exchange, "GET")) return
        val base = ctx.activeState.get().payload
        val liveTraces = ctx.tracesForSnapshot(base.snapshotHash)
        val liveCaps = RunCapabilitiesEvaluator.evaluate(base.snapshot, hasExecutionTraces = liveTraces.isNotEmpty())
        ctx.sendOkJson(exchange, base.copy(traces = liveTraces, capabilities = liveCaps))
    }

    fun handleSnapshots(exchange: HttpExchange) {
        if (!ctx.authorize(exchange, "GET")) return
        val activeHash = ctx.activeState.get().payload.snapshotHash
        val list = ctx.cacheManager.listCachedSnapshots(activeHash).map { meta ->
            RunCapabilitiesEvaluator.toUiMeta(meta, ctx.tracesForSnapshot(meta.id))
        }
        ctx.sendOkJson(exchange, UiSnapshotsPayload(activeHash, list))
    }

    fun handleActivateSnapshot(exchange: HttpExchange) {
        if (!ctx.authorize(exchange, "PUT")) return
        val body = ctx.readLimitedBody(exchange) ?: return
        val targetId = ctx.extractRequiredJsonField(exchange, body, "id") ?: return

        if (!UiHttpSecurity.isSafeSnapshotId(targetId)) {
            return UiHttpSecurity.sendError(exchange, 400, "Invalid snapshot id format: $targetId")
        }
        if (!ctx.refreshInProgress.compareAndSet(false, true)) {
            return UiHttpSecurity.sendError(exchange, 409, "Snapshot refresh or switch already in progress.")
        }
        try {
            val current = ctx.activeState.get()
            if (current.payload.snapshotHash == targetId) {
                ctx.sendOkJson(exchange, current.payload)
                return
            }
            val loaded = try {
                ctx.cacheManager.loadCachedSnapshotById(targetId)
            } catch (ex: Exception) {
                return UiHttpSecurity.sendError(exchange, 400, "Failed to read snapshot '$targetId': ${ex.message}")
            } ?: return UiHttpSecurity.sendError(exchange, 404, "Snapshot not found: $targetId")

            val newState = ctx.buildActiveState(targetId, loaded)
            ctx.activeState.set(newState)
            ctx.sendOkJson(exchange, newState.payload)
        } finally {
            ctx.refreshInProgress.set(false)
        }
    }

    fun handleStatus(exchange: HttpExchange) {
        if (!ctx.authorize(exchange, "GET")) return
        val payload = ctx.activeState.get().payload
        val status = ctx.cacheManager.currentStatus(
            activeHash = payload.snapshotHash,
            requestedTasks = payload.snapshot.requestedTasks,
            projectProperties = payload.snapshot.collector?.flags.orEmpty()
        )
        ctx.sendOkJson(
            exchange,
            UiStatusPayload(status.stale, status.currentHash, status.snapshotHash, ctx.refreshInProgress.get())
        )
    }

    fun handleRefresh(exchange: HttpExchange) {
        if (!ctx.authorize(exchange, "POST")) return
        if (!ctx.refreshInProgress.compareAndSet(false, true)) {
            UiHttpSecurity.sendError(exchange, 409, "Snapshot refresh already in progress.")
            return
        }
        try {
            val current = ctx.activeState.get().payload.snapshot
            val resolution = ctx.cacheManager.snapshot(
                requestedTasks = current.requestedTasks,
                projectProperties = current.collector?.flags.orEmpty(),
                refresh = true
            )
            val newState = ctx.buildActiveState(resolution.configHash, resolution.snapshot)
            ctx.activeState.set(newState)
            ctx.sendOkJson(exchange, newState.payload)
        } catch (ex: Exception) {
            UiHttpSecurity.sendError(exchange, 500, "Refresh failed: ${ex.message ?: "unknown error"}")
        } finally {
            ctx.refreshInProgress.set(false)
        }
    }

    fun handlePrefs(exchange: HttpExchange) {
        if (!ctx.authorize(exchange)) return
        when (exchange.requestMethod.uppercase()) {
            "GET" -> ctx.sendOkJson(exchange, ctx.prefsStore.load())
            "PUT" -> {
                val rawBody = ctx.readLimitedBody(exchange) ?: return
                val parsed = try {
                    ctx.prefsStore.decodeLenient(rawBody)
                } catch (_: Exception) {
                    return UiHttpSecurity.sendError(exchange, 400, "Invalid preferences JSON")
                }
                ctx.sendOkJson(exchange, ctx.prefsStore.save(parsed))
            }
            else -> UiHttpSecurity.sendError(exchange, 405, "Method not allowed; expected GET or PUT")
        }
    }
}
