package dev.gwire.server

import com.sun.net.httpserver.HttpExchange
import dev.gwire.core.analysis.graph.GraphIndex
import dev.gwire.core.analysis.health.HealthAnalyzer
import dev.gwire.core.analysis.health.HealthReport
import dev.gwire.core.cache.CacheResolution
import dev.gwire.core.cache.SnapshotCacheManager
import dev.gwire.core.model.TaskGraphSnapshot
import dev.gwire.core.trace.store.TraceStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal data class ActiveGraphState(
    val index: GraphIndex,
    val payload: UiSnapshotPayload,
    val health: HealthReport
)

/**
 * Shared thread-safe state, JSON serializer, and HTTP exchange helpers for UI server route handlers.
 */
internal class UiServerContext(
    val cacheManager: SnapshotCacheManager,
    initialResolution: CacheResolution,
    val token: String,
    val prefsStore: UiPreferencesStore
) {
    val json = Json { encodeDefaults = true }
    val traceStore = TraceStore(cacheManager)
    val activeState = AtomicReference(
        buildActiveState(initialResolution.configHash, initialResolution.snapshot)
    )
    val refreshInProgress = AtomicBoolean(false)

    fun tracesForSnapshot(snapshotHash: String): List<UiTraceRef> =
        traceStore.list(snapshotId = snapshotHash).map(RunCapabilitiesEvaluator::toUiTraceRef)

    fun buildActiveState(snapshotHash: String, snapshot: TaskGraphSnapshot): ActiveGraphState {
        val index = GraphIndex.from(snapshot)
        val traces = tracesForSnapshot(snapshotHash)
        return ActiveGraphState(
            index = index,
            payload = UiPayloadBuilder.build(snapshotHash, index, traces),
            health = HealthAnalyzer.analyze(index)
        )
    }

    fun authorize(exchange: HttpExchange, method: String? = null): Boolean {
        return UiHttpSecurity.validateHost(exchange) &&
            UiHttpSecurity.validateToken(exchange, token) &&
            (method == null || UiHttpSecurity.requireMethod(exchange, method))
    }

    inline fun <reified T> sendOkJson(exchange: HttpExchange, body: T) {
        UiHttpSecurity.sendJson(exchange, 200, json.encodeToString(body))
    }

    fun requireParam(exchange: HttpExchange, params: Map<String, String>, key: String): String? {
        val value = params[key]?.takeIf { it.isNotBlank() }
        if (value == null) {
            UiHttpSecurity.sendError(exchange, 400, "Missing required query parameter: $key")
        }
        return value
    }

    fun readLimitedBody(exchange: HttpExchange): String? {
        return exchange.requestBody.use { stream ->
            val bytes = stream.readNBytes(MAX_JSON_BODY_BYTES + 1)
            if (bytes.size > MAX_JSON_BODY_BYTES) {
                UiHttpSecurity.sendError(exchange, 413, "Request payload too large")
                return null
            }
            String(bytes, Charsets.UTF_8)
        }
    }

    fun extractRequiredJsonField(exchange: HttpExchange, rawBody: String, field: String): String? {
        val value = runCatching {
            json.parseToJsonElement(rawBody).jsonObject[field]?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        if (value == null) {
            UiHttpSecurity.sendError(exchange, 400, "Missing required JSON field: $field")
        }
        return value
    }

    fun loadOptionalResourceBytes(resourcePath: String): ByteArray? {
        val stream = UiServerContext::class.java.getResourceAsStream(resourcePath) ?: return null
        return stream.use { it.readAllBytes() }
    }

    companion object {
        private const val MAX_JSON_BODY_BYTES = 65_536
    }
}
