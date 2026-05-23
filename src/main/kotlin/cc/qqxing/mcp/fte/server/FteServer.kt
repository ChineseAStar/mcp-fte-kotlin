package cc.qqxing.mcp.fte.server

import cc.qqxing.mcp.fte.engine.ChunkEngine
import cc.qqxing.mcp.fte.engine.SessionManager
import cc.qqxing.mcp.fte.protocol.*
import cc.qqxing.mcp.fte.uri.UriHandler
import cc.qqxing.mcp.fte.uri.UriRegistry
import cc.qqxing.mcp.fte.uri.LocalFileHandler
import io.modelcontextprotocol.kotlin.sdk.shared.Transport
import io.modelcontextprotocol.kotlin.sdk.shared.TransportSendOptions
import io.modelcontextprotocol.kotlin.sdk.types.*
import kotlinx.serialization.json.*

/**
 * Configuration for the File Transfer Extension server side.
 *
 * @param sandbox  Directories accessible via file://. Default empty = no file:// access.
 *                 Set `["/"]` (Unix) or `["C:\\"]` (Windows) for full filesystem access.
 * @param customHandlers  Additional URI scheme handlers (e.g. "content" → AndroidContentHandler).
 * @param maxChunkSize  Max bytes per chunk. Default 2MB.
 * @param ttlSeconds  Session idle timeout. Default 300s.
 */
data class FteConfig(
    val sandbox: List<String> = emptyList(),
    val customHandlers: Map<String, UriHandler> = emptyMap(),
    val maxChunkSize: Int = 2 * 1024 * 1024,
    val ttlSeconds: Long = 300,
)

object FteServer {

    fun augmentCapabilities(
        capabilities: ServerCapabilities,
        config: FteConfig,
    ): ServerCapabilities {
        val schemes = buildList {
            if (config.sandbox.isNotEmpty()) add("file")
            addAll(config.customHandlers.keys)
        }
        val fteCap = buildJsonObject {
            put("supported_schemes", buildJsonArray { schemes.forEach { add(JsonPrimitive(it)) } })
            put("max_chunk_size", JsonPrimitive(config.maxChunkSize))
        }
        val existing = capabilities.experimental ?: buildJsonObject { }
        val merged = JsonObject(existing.toMutableMap().apply { put(EXTENSION_ID, fteCap) })
        return capabilities.copy(experimental = merged)
    }

    fun wrapTransport(delegate: Transport, config: FteConfig): Transport {
        val registry = UriRegistry()
        if (config.sandbox.isNotEmpty()) registry.register(LocalFileHandler(config.sandbox))
        config.customHandlers.forEach { (_, h) -> registry.register(h) }

        val engine = ChunkEngine(
            registry = registry,
            sessionManager = SessionManager(config.ttlSeconds),
            maxChunkSize = config.maxChunkSize,
        )
        return FteTransportWrapper(delegate, engine)
    }
}

internal class FteTransportWrapper(
    private val delegate: Transport,
    private val engine: ChunkEngine,
) : Transport {

    private var upstreamHandler: (suspend (JSONRPCMessage) -> Unit)? = null

    override suspend fun start() = delegate.start()
    override suspend fun close() = delegate.close()
    override suspend fun send(message: JSONRPCMessage, options: TransportSendOptions?) = delegate.send(message, options)
    override fun onClose(block: () -> Unit) = delegate.onClose(block)
    override fun onError(block: (Throwable) -> Unit) = delegate.onError(block)

    override fun onMessage(block: suspend (JSONRPCMessage) -> Unit) {
        upstreamHandler = block
        delegate.onMessage { message ->
            when {
                message is JSONRPCRequest && Methods.isFteMethod(message.method) -> handleFteRequest(message)
                else -> block(message)
            }
        }
    }

    private suspend fun handleFteRequest(request: JSONRPCRequest) {
        val p = (request.params as? JsonObject) ?: buildJsonObject { }

        try {
            val resultMeta = dispatchFte(request.method, p)
            delegate.send(JSONRPCResponse(id = request.id, result = EmptyResult(meta = resultMeta)), null)
        } catch (e: FteException) {
            // FteException.code maps directly to JSON-RPC error code (includes FteUriException)
            delegate.send(JSONRPCError(id = request.id, error = RPCError(e.fteErrorCode, e.message ?: "FTE error")), null)
        } catch (e: Exception) {
            delegate.send(JSONRPCError(id = request.id, error = RPCError(-32603, e.message ?: "Internal error")), null)
        }
    }

    private fun dispatchFte(method: String, p: JsonObject): JsonObject = when (method) {
        Methods.READ_INIT -> {
            val resp = engine.handleReadInit(ReadInitRequest(p.string("uri")))
            readInitToJson(resp)
        }
        Methods.READ_CHUNK -> {
            val resp = engine.handleReadChunk(ReadChunkRequest(p.string("transfer_id"), p.long("offset"), p.int("length")))
            readChunkToJson(resp)
        }
        Methods.READ_CLOSE -> {
            engine.handleReadClose(ReadCloseRequest(p.string("transfer_id")))
            emptyMeta()
        }
        Methods.WRITE_INIT -> {
            val resp = engine.handleWriteInit(WriteInitRequest(p.string("uri"), p.longOrNull("expected_size"), p.boolean("force")))
            writeInitToJson(resp)
        }
        Methods.WRITE_CHUNK -> {
            val resp = engine.handleWriteChunk(WriteChunkRequest(p.string("transfer_id"), p.long("offset"), p.string("data")))
            writeChunkToJson(resp)
        }
        Methods.WRITE_CLOSE -> {
            val resp = engine.handleWriteClose(WriteCloseRequest(p.string("transfer_id"), p.stringOrNull("hash_algorithm"), p.stringOrNull("expected_hash")))
            writeCloseToJson(resp)
        }
        Methods.ABORT -> {
            engine.handleAbort(AbortRequest(p.string("transfer_id")))
            emptyMeta()
        }
        else -> throw FteException(-32601, "Unknown FTE method: $method")
    }

    private fun readInitToJson(r: ReadInitResponse) = buildJsonObject {
        put("transfer_id", JsonPrimitive(r.transferId)); put("total_size", JsonPrimitive(r.totalSize)); put("ttl", JsonPrimitive(r.ttl))
    }
    private fun readChunkToJson(r: ReadChunkResponse) = buildJsonObject {
        put("data", JsonPrimitive(r.data)); put("eof", JsonPrimitive(r.eof))
    }
    private fun writeInitToJson(r: WriteInitResponse) = buildJsonObject {
        put("transfer_id", JsonPrimitive(r.transferId)); put("ttl", JsonPrimitive(r.ttl))
    }
    private fun writeChunkToJson(r: WriteChunkResponse) = buildJsonObject {
        put("bytes_written", JsonPrimitive(r.bytesWritten))
    }
    private fun writeCloseToJson(r: WriteCloseResponse) = buildJsonObject {
        if (r.verified != null) put("verified", JsonPrimitive(r.verified))
    }
    private fun emptyMeta() = buildJsonObject { }

    private fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.content ?: throw FteException(-32602, "Missing: $key")
    private fun JsonObject.long(key: String) = this[key]?.jsonPrimitive?.longOrNull ?: throw FteException(-32602, "Invalid: $key")
    private fun JsonObject.int(key: String) = this[key]?.jsonPrimitive?.intOrNull ?: throw FteException(-32602, "Invalid: $key")
    private fun JsonObject.boolean(key: String) = this[key]?.jsonPrimitive?.booleanOrNull ?: false
    private fun JsonObject.stringOrNull(key: String) = this[key]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.longOrNull(key: String) = this[key]?.jsonPrimitive?.longOrNull
}
