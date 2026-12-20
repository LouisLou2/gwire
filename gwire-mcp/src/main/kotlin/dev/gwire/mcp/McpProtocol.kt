package dev.gwire.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class McpInvalidParamsException(message: String) : IllegalArgumentException(message)

/**
 * Spec-compliant MCP stdio JSON-RPC 2.0 constants, error constructors, and schema envelope helpers.
 */
internal object McpProtocol {
    const val JSON_RPC_VERSION = "2.0"
    const val MCP_SCHEMA_VERSION = 1
    const val SERVER_NAME = "gwire"
    const val SERVER_VERSION = "0.1.0"

    val SUPPORTED_PROTOCOL_VERSIONS: List<String> = listOf("2025-03-26", "2024-11-05")

    const val PARSE_ERROR = -32700
    const val INVALID_REQUEST = -32600
    const val METHOD_NOT_FOUND = -32601
    const val INVALID_PARAMS = -32602

    val mcpJson = Json { encodeDefaults = true }

    fun negotiateProtocolVersion(requested: String?): String =
        if (requested != null && requested in SUPPORTED_PROTOCOL_VERSIONS) {
            requested
        } else {
            SUPPORTED_PROTOCOL_VERSIONS.first()
        }

    fun jsonRpcResult(id: JsonElement?, result: JsonObject): JsonObject = buildJsonObject {
        put("jsonrpc", JSON_RPC_VERSION)
        put("id", id ?: JsonNull)
        put("result", result)
    }

    fun jsonRpcError(
        id: JsonElement?,
        code: Int,
        message: String,
        data: JsonElement? = null
    ): JsonObject = buildJsonObject {
        put("jsonrpc", JSON_RPC_VERSION)
        put("id", id ?: JsonNull)
        put(
            "error",
            buildJsonObject {
                put("code", code)
                put("message", message)
                if (data != null) put("data", data)
            }
        )
    }

    fun mcpToolTextResult(payload: JsonObject, isError: Boolean = false): JsonObject {
        val text = mcpJson.encodeToString(JsonObject.serializer(), payload)
        return buildJsonObject {
            put(
                "content",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("type", "text")
                            put("text", text)
                        }
                    )
                }
            )
            put("structuredContent", payload)
            put("isError", JsonPrimitive(isError))
        }
    }
}
