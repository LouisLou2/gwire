package dev.gwire.server

import com.sun.net.httpserver.HttpExchange
import kotlinx.serialization.json.Json
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Stateless loopback security validation, token checking, and HTTP response helpers for [GwireUiServer].
 */
internal object UiHttpSecurity {
    private val HEX = "0123456789abcdef".toCharArray()
    private val errorJson = Json { encodeDefaults = true }

    fun generateToken(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(HEX[v ushr 4])
            sb.append(HEX[v and 0x0F])
        }
        return sb.toString()
    }

    fun validateHost(exchange: HttpExchange): Boolean {
        val rawHost = exchange.requestHeaders.getFirst("Host")?.trim()
        if (rawHost.isNullOrEmpty()) {
            sendError(exchange, 403, "Forbidden: missing Host header")
            return false
        }
        val colonIdx = rawHost.indexOf(':')
        val hostname = if (colonIdx < 0) {
            rawHost
        } else {
            val portPart = rawHost.substring(colonIdx + 1)
            if (portPart.isEmpty() || portPart.indexOf(':') >= 0 || portPart.toIntOrNull() == null) {
                sendError(exchange, 403, "Forbidden: invalid Host header")
                return false
            }
            rawHost.substring(0, colonIdx)
        }
        val allowed = hostname.equals("127.0.0.1", ignoreCase = true) ||
            hostname.equals("localhost", ignoreCase = true)
        if (!allowed) {
            sendError(exchange, 403, "Forbidden: untrusted Host header")
            return false
        }
        return true
    }

    fun validateToken(exchange: HttpExchange, expectedToken: String): Boolean {
        val headerToken = exchange.requestHeaders.getFirst("X-Gwire-Token")?.trim()
        val queryToken = parseQueryParams(exchange.requestURI.rawQuery)["token"]
        val candidate = headerToken ?: queryToken
        if (candidate.isNullOrEmpty()) {
            sendError(exchange, 403, "Forbidden: missing token")
            return false
        }
        val matches = MessageDigest.isEqual(
            candidate.toByteArray(Charsets.UTF_8),
            expectedToken.toByteArray(Charsets.UTF_8)
        )
        if (!matches) {
            sendError(exchange, 403, "Forbidden: invalid token")
            return false
        }
        return true
    }

    fun requireMethod(exchange: HttpExchange, expected: String): Boolean {
        if (!exchange.requestMethod.equals(expected, ignoreCase = true)) {
            sendError(exchange, 405, "Method not allowed; expected $expected")
            return false
        }
        return true
    }

    fun isSafeAssetRelativePath(relPath: String): Boolean {
        if (relPath.isBlank() || relPath.startsWith("/") || relPath.contains('\\') || relPath.contains("//")) {
            return false
        }
        for (ch in relPath) {
            if (ch.code < 0x20 || ch.code == 0x7F) return false
        }
        val segments = relPath.split('/')
        return segments.none { it.isEmpty() || it == "." || it == ".." }
    }

    fun isSafeSnapshotId(id: String): Boolean = SAFE_SNAPSHOT_ID_REGEX.matches(id)

    private val SAFE_SNAPSHOT_ID_REGEX = Regex("^[A-Za-z0-9_-]{8,128}$")

    fun resolveAssetContentType(relPath: String): String {
        val lower = relPath.lowercase()
        return when {
            lower.endsWith(".js") || lower.endsWith(".mjs") -> "application/javascript; charset=utf-8"
            lower.endsWith(".css") -> "text/css; charset=utf-8"
            lower.endsWith(".svg") -> "image/svg+xml"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".woff2") -> "font/woff2"
            lower.endsWith(".json") -> "application/json; charset=utf-8"
            else -> "application/octet-stream"
        }
    }

    fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = HashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eqIdx = pair.indexOf('=')
            val key = if (eqIdx < 0) pair else pair.substring(0, eqIdx)
            val value = if (eqIdx < 0) "" else pair.substring(eqIdx + 1)
            result[URLDecoder.decode(key, Charsets.UTF_8)] = URLDecoder.decode(value, Charsets.UTF_8)
        }
        return result
    }

    fun sendError(exchange: HttpExchange, status: Int, message: String) {
        sendJson(exchange, status, errorJson.encodeToString(UiErrorPayload(message)))
    }

    fun sendJson(exchange: HttpExchange, status: Int, body: String) {
        sendBytes(exchange, status, "application/json; charset=utf-8", body.toByteArray(Charsets.UTF_8))
    }

    fun sendBytes(exchange: HttpExchange, status: Int, contentType: String, bytes: ByteArray) {
        exchange.responseHeaders.set("Content-Type", contentType)
        exchange.responseHeaders.set("Cache-Control", "no-store")
        exchange.responseHeaders.set("X-Content-Type-Options", "nosniff")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { out ->
            out.write(bytes)
        }
    }
}
