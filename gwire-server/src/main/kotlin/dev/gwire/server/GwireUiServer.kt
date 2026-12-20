package dev.gwire.server

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.gwire.core.cache.CacheResolution
import dev.gwire.core.cache.SnapshotCacheManager
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Hardened 100% offline local HTTP server for `gwire ui`.
 * Reuses a pre-indexed [dev.gwire.core.analysis.graph.GraphIndex] across all query endpoints and
 * rebuilds only on startup, snapshot switch, or refresh.
 */
class GwireUiServer(
    cacheManager: SnapshotCacheManager,
    initialResolution: CacheResolution,
    requestedPort: Int = 0,
    val token: String = UiHttpSecurity.generateToken(),
    prefsStore: UiPreferencesStore = UiPreferencesStore()
) {
    private val ctx = UiServerContext(cacheManager, initialResolution, token, prefsStore)
    private val adminRoutes = UiAdminRoutes(ctx)
    private val queryRoutes = UiQueryRoutes(ctx)
    private val traceRoutes = UiTraceRoutes(ctx)

    private val indexHtmlBytes: ByteArray = ctx.loadOptionalResourceBytes("/ui/index.html")
        ?: error("Missing embedded UI resource: /ui/index.html")
    private val assetCache = ConcurrentHashMap<String, ByteArray>()

    private val executor: ExecutorService = Executors.newFixedThreadPool(4)
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", requestedPort), 0)

    val port: Int
        get() = server.address.port

    val entryUrl: String
        get() = "http://127.0.0.1:$port/ui/$token/"

    init {
        server.executor = executor
        server.createContext("/assets/") { exchange -> handleAsset(exchange) }
        server.createContext("/api/snapshot") { exchange -> adminRoutes.handleSnapshot(exchange) }
        server.createContext("/api/snapshots/active") { exchange -> adminRoutes.handleActivateSnapshot(exchange) }
        server.createContext("/api/snapshots") { exchange -> adminRoutes.handleSnapshots(exchange) }
        server.createContext("/api/status") { exchange -> adminRoutes.handleStatus(exchange) }
        server.createContext("/api/refresh") { exchange -> adminRoutes.handleRefresh(exchange) }
        server.createContext("/api/why") { exchange -> queryRoutes.handleWhy(exchange) }
        server.createContext("/api/path") { exchange -> queryRoutes.handlePath(exchange) }
        server.createContext("/api/blast-radius") { exchange -> queryRoutes.handleBlastRadius(exchange) }
        server.createContext("/api/explain") { exchange -> queryRoutes.handleExplain(exchange) }
        server.createContext("/api/source-location") { exchange -> queryRoutes.handleSourceLocation(exchange) }
        server.createContext("/api/health") { exchange -> queryRoutes.handleHealth(exchange) }
        server.createContext("/api/diff") { exchange -> queryRoutes.handleDiff(exchange) }
        server.createContext("/api/traces") { exchange -> traceRoutes.handle(exchange) }
        server.createContext("/api/prefs") { exchange -> adminRoutes.handlePrefs(exchange) }
        server.createContext("/") { exchange -> handleRootOrUi(exchange) }
    }

    fun start() {
        server.start()
    }

    fun stop() {
        server.stop(0)
        executor.shutdownNow()
    }

    private fun handleRootOrUi(exchange: HttpExchange) {
        if (!UiHttpSecurity.validateHost(exchange)) return
        val path = exchange.requestURI.path
        if (path == "/ui/$token" || path == "/ui/$token/") {
            if (!UiHttpSecurity.requireMethod(exchange, "GET")) return
            UiHttpSecurity.sendBytes(exchange, 200, "text/html; charset=utf-8", indexHtmlBytes)
            return
        }
        UiHttpSecurity.sendError(exchange, 403, "Forbidden")
    }

    private fun handleAsset(exchange: HttpExchange) {
        if (!UiHttpSecurity.validateHost(exchange) || !UiHttpSecurity.requireMethod(exchange, "GET")) return
        val rawPath = exchange.requestURI.path ?: ""
        if (!rawPath.startsWith("/assets/")) {
            UiHttpSecurity.sendError(exchange, 404, "Not found")
            return
        }
        val relPath = rawPath.removePrefix("/assets/")
        if (!UiHttpSecurity.isSafeAssetRelativePath(relPath)) {
            UiHttpSecurity.sendError(exchange, 403, "Forbidden asset path")
            return
        }
        val bytes = assetCache[relPath] ?: ctx.loadOptionalResourceBytes("/ui/assets/$relPath")?.also {
            assetCache.putIfAbsent(relPath, it)
        }
        if (bytes == null) {
            UiHttpSecurity.sendError(exchange, 404, "Not found")
            return
        }
        UiHttpSecurity.sendBytes(exchange, 200, UiHttpSecurity.resolveAssetContentType(relPath), bytes)
    }
}
