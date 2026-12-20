package me.nathanfallet.reelay.presentation.tools

import io.ktor.util.logging.KtorSimpleLogger
import io.ktor.util.logging.error
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.coroutines.CancellationException
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.*
import me.nathanfallet.reelay.api.Serialization

private val toolLogger = KtorSimpleLogger("reelay.mcp")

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

fun CallToolRequest.double(name: String): Double? = arguments?.get(name)?.jsonPrimitive?.doubleOrNull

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

fun JsonObjectBuilder.numberProperty(name: String, description: String) =
    putJsonObject(name) { put("type", "number"); put("description", description) }

fun JsonObjectBuilder.booleanProperty(name: String, description: String) =
    putJsonObject(name) { put("type", "boolean"); put("description", description) }

fun JsonObjectBuilder.arrayProperty(name: String, itemType: String, description: String) =
    putJsonObject(name) {
        put("type", "array")
        putJsonObject("items") { put("type", itemType) }
        put("description", description)
    }

/** A required argument, or an error the agent can read. */
fun CallToolRequest.requireLong(name: String): Long =
    long(name) ?: throw IllegalArgumentException("A \"$name\" argument (a number) is required.")

fun CallToolRequest.requireString(name: String): String =
    string(name) ?: throw IllegalArgumentException("A \"$name\" argument is required.")

/** The arguments decoded into an API request type, so the MCP and REST surfaces share one contract. */
inline fun <reified T> CallToolRequest.decode(): T = try {
    Serialization.json.decodeFromJsonElement<T>(arguments ?: JsonObject(emptyMap()))
} catch (e: kotlinx.serialization.SerializationException) {
    throw IllegalArgumentException("Invalid arguments: ${e.message}")
}

/**
 * Registers a tool whose failures come back as readable tool errors rather than protocol errors:
 * a refused input (cadence, validation) is something the agent must read and act on. Unexpected
 * failures keep their details in the server log.
 */
fun Server.tool(
    name: String,
    description: String,
    inputSchema: ToolSchema = ToolSchema(),
    handler: suspend (CallToolRequest) -> CallToolResult,
) = addTool(name = name, description = description, inputSchema = inputSchema) { request ->
    try {
        handler(request)
    } catch (e: CancellationException) {
        throw e
    } catch (e: IllegalArgumentException) {
        toolError(e.message ?: "Invalid arguments.")
    } catch (e: IllegalStateException) {
        toolError(e.message ?: "Not possible in the current state.")
    } catch (e: PlatformException) {
        toolError(e.message ?: "The platform refused the request.")
    } catch (e: Exception) {
        toolLogger.error("MCP tool $name failed", e)
        toolError("Internal error while running $name.")
    }
}

/** Shorthand for a tool input schema. */
fun schema(required: List<String> = emptyList(), properties: JsonObjectBuilder.() -> Unit = {}) =
    ToolSchema(properties = buildJsonObject(properties), required = required.ifEmpty { null })
