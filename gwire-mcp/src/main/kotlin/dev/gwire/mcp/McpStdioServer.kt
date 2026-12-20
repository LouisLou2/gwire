package dev.gwire.mcp

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.PrintWriter

/**
 * Line-delimited JSON-RPC 2.0 stdio transport for `gwire mcp`.
 * Writes strictly valid JSON-RPC responses to [output] and all diagnostics to [err].
 */
class McpStdioServer(
    private val input: BufferedReader,
    private val output: PrintWriter,
    private val err: PrintWriter,
    private val dispatcher: McpToolDispatcher
) {
    fun run() {
        while (true) {
            val line = input.readLine() ?: break
            if (line.isBlank()) continue
            val response = handleLine(line) ?: continue
            output.println(McpProtocol.mcpJson.encodeToString(JsonObject.serializer(), response))
            output.flush()
        }
    }

    internal fun handleLine(line: String): JsonObject? {
        val parsed = try {
            Json.parseToJsonElement(line)
        } catch (ex: SerializationException) {
            err.println("[gwire-mcp] Parse error: ${ex.message}")
            err.flush()
            return McpProtocol.jsonRpcError(null, McpProtocol.PARSE_ERROR, "Parse error: invalid JSON.")
        } catch (ex: Exception) {
            err.println("[gwire-mcp] Unexpected parse failure: ${ex.message}")
            err.flush()
            return McpProtocol.jsonRpcError(null, McpProtocol.PARSE_ERROR, "Parse error: invalid JSON.")
        }

        val req = parsed as? JsonObject
            ?: return McpProtocol.jsonRpcError(null, McpProtocol.INVALID_REQUEST, "JSON-RPC request must be an object.")

        val id: JsonElement? = req["id"]
        val method = req["method"]?.jsonPrimitive?.contentOrNull
            ?: return McpProtocol.jsonRpcError(id, McpProtocol.INVALID_REQUEST, "Missing JSON-RPC 'method'.")

        val version = req["jsonrpc"]?.jsonPrimitive?.contentOrNull
        if (version != McpProtocol.JSON_RPC_VERSION) {
            return McpProtocol.jsonRpcError(id, McpProtocol.INVALID_REQUEST, "Unsupported jsonrpc version.")
        }

        val isNotification = id == null || method.startsWith("notifications/")
        if (isNotification && id == null) {
            return null
        }

        val params = (req["params"] as? JsonObject) ?: JsonObject(emptyMap())
        val response = dispatchRequest(id, method, params)
        return if (isNotification) null else response
    }

    private fun dispatchRequest(id: JsonElement?, method: String, params: JsonObject): JsonObject =
        when (method) {
            "initialize" -> {
                val clientVersion = params["protocolVersion"]?.jsonPrimitive?.contentOrNull
                val negotiated = McpProtocol.negotiateProtocolVersion(clientVersion)
                val result = buildJsonObject {
                    put("protocolVersion", negotiated)
                    put(
                        "capabilities",
                        buildJsonObject {
                            put("tools", buildJsonObject { put("listChanged", false) })
                        }
                    )
                    put(
                        "serverInfo",
                        buildJsonObject {
                            put("name", McpProtocol.SERVER_NAME)
                            put("version", McpProtocol.SERVER_VERSION)
                        }
                    )
                }
                McpProtocol.jsonRpcResult(id, result)
            }
            "ping" -> McpProtocol.jsonRpcResult(id, JsonObject(emptyMap()))
            "tools/list" -> McpProtocol.jsonRpcResult(
                id,
                buildJsonObject { put("tools", McpToolRegistry.toolDefinitions()) }
            )
            "tools/call" -> handleToolsCall(id, params)
            else -> McpProtocol.jsonRpcError(id, McpProtocol.METHOD_NOT_FOUND, "Method not found: $method")
        }

    private fun handleToolsCall(id: JsonElement?, params: JsonObject): JsonObject {
        val toolName = params["name"]?.jsonPrimitive?.contentOrNull
            ?: return McpProtocol.jsonRpcError(id, McpProtocol.INVALID_PARAMS, "Missing required 'name' in tools/call.")
        val args = when (val argsElement = params["arguments"]) {
            null -> JsonObject(emptyMap())
            is JsonObject -> argsElement
            else -> return McpProtocol.jsonRpcError(
                id,
                McpProtocol.INVALID_PARAMS,
                "'arguments' in tools/call must be a JSON object."
            )
        }

        return try {
            val payload = dispatcher.callTool(toolName, args)
            McpProtocol.jsonRpcResult(id, McpProtocol.mcpToolTextResult(payload, isError = false))
        } catch (ex: McpInvalidParamsException) {
            McpProtocol.jsonRpcError(id, McpProtocol.INVALID_PARAMS, ex.message ?: "Invalid tool parameters.")
        } catch (ex: Exception) {
            err.println("[gwire-mcp] Tool '$toolName' execution failed: ${ex.message}")
            err.flush()
            val errorPayload = buildJsonObject {
                put("mcpSchemaVersion", McpProtocol.MCP_SCHEMA_VERSION)
                put("error", ex.message ?: ex::class.simpleName.orEmpty())
            }
            McpProtocol.jsonRpcResult(id, McpProtocol.mcpToolTextResult(errorPayload, isError = true))
        }
    }
}
