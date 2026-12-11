package me.nathanfallet.reelay.presentation.tools

import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.*
import me.nathanfallet.reelay.api.Serialization

/** A failed MCP tool result carrying a human-readable error message. */
fun toolError(message: String): CallToolResult =
    CallToolResult(content = listOf(TextContent(message)), isError = true)

/** A successful MCP tool result carrying a plain message. */
fun toolText(message: String): CallToolResult =
    CallToolResult(content = listOf(TextContent(message)))

/** A successful MCP tool result carrying [value] as JSON, in the REST API's wire format. */
inline fun <reified T> toolJson(value: T): CallToolResult =
    CallToolResult(content = listOf(TextContent(Serialization.json.encodeToString(value))))

/** Typed argument reads; null when absent or of the wrong type. */
fun CallToolRequest.string(name: String): String? =
    arguments?.get(name)?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

fun CallToolRequest.long(name: String): Long? = arguments?.get(name)?.jsonPrimitive?.longOrNull

fun CallToolRequest.int(name: String): Int? = arguments?.get(name)?.jsonPrimitive?.intOrNull

fun CallToolRequest.boolean(name: String): Boolean? = arguments?.get(name)?.jsonPrimitive?.booleanOrNull

fun CallToolRequest.longList(name: String): List<Long>? =
    (arguments?.get(name) as? JsonArray)?.mapNotNull { it.jsonPrimitive.longOrNull }

fun CallToolRequest.stringList(name: String): List<String>? =
    (arguments?.get(name) as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }

/** JSON-schema property helpers, to keep the tool declarations readable. */
fun JsonObjectBuilder.stringProperty(name: String, description: String) =
    putJsonObject(name) { put("type", "string"); put("description", description) }

fun JsonObjectBuilder.integerProperty(name: String, description: String) =
    putJsonObject(name) { put("type", "integer"); put("description", description) }

fun JsonObjectBuilder.booleanProperty(name: String, description: String) =
    putJsonObject(name) { put("type", "boolean"); put("description", description) }

fun JsonObjectBuilder.arrayProperty(name: String, itemType: String, description: String) =
    putJsonObject(name) {
        put("type", "array")
        putJsonObject("items") { put("type", itemType) }
        put("description", description)
    }
