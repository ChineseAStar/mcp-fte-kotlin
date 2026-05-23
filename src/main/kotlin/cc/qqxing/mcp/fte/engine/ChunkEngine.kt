package cc.qqxing.mcp.fte.engine

import cc.qqxing.mcp.fte.protocol.*
import cc.qqxing.mcp.fte.uri.UriRegistry
import java.util.Base64

class ChunkEngine(
    private val registry: UriRegistry,
    private val sessionManager: SessionManager = SessionManager(),
    private val maxChunkSize: Int = 2 * 1024 * 1024,
) {
    // ── Read ──

    fun handleReadInit(request: ReadInitRequest): ReadInitResponse {
        val handler = registry.resolve(request.uri)
        val size = handler.getSize(request.uri)
        val session = sessionManager.create(uri = request.uri, direction = TransferSession.Direction.READ, totalSize = size)
        return ReadInitResponse(transferId = session.id, totalSize = size, ttl = sessionManager.ttlSeconds)
    }

    fun handleReadChunk(request: ReadChunkRequest): ReadChunkResponse {
        val session = sessionManager.get(request.transferId)
        require(session.direction == TransferSession.Direction.READ) {
            "Session ${request.transferId} is not a read session"
        }
        require(request.offset >= 0 && request.offset < session.totalSize) {
            throw FteException(FteErrorCodes.INVALID_OFFSET, "Offset ${request.offset} out of range")
        }
        val handler = registry.resolve(session.uri)
        val chunkSize = minOf(request.length, maxChunkSize)
        val data = handler.readChunk(session.uri, request.offset, chunkSize)
        val eof = request.offset + data.size >= session.totalSize
        return ReadChunkResponse(data = Base64.getEncoder().encodeToString(data), eof = eof)
    }

    fun handleReadClose(request: ReadCloseRequest) {
        val session = sessionManager.get(request.transferId)
        registry.resolve(session.uri).close(session.uri)
        sessionManager.remove(session.id)
    }

    // ── Write ──

    fun handleWriteInit(request: WriteInitRequest): WriteInitResponse {
        val handler = registry.resolve(request.uri)
        if (!request.force) {
            try { handler.getSize(request.uri); throw FteException(FteErrorCodes.WRITE_CONFLICT, "Target already exists: ${request.uri}") }
            catch (e: FteException) { if (e.fteErrorCode == FteErrorCodes.WRITE_CONFLICT) throw e /* FILE_NOT_FOUND is OK, proceed */ }
        }
        val session = sessionManager.create(
            uri = request.uri, direction = TransferSession.Direction.WRITE,
            totalSize = request.expectedSize ?: -1,
        )
        return WriteInitResponse(transferId = session.id, ttl = sessionManager.ttlSeconds)
    }

    fun handleWriteChunk(request: WriteChunkRequest): WriteChunkResponse {
        val session = sessionManager.get(request.transferId)
        require(session.direction == TransferSession.Direction.WRITE) {
            "Session ${request.transferId} is not a write session"
        }
        val data = Base64.getDecoder().decode(request.data)
        registry.resolve(session.uri).writeChunk(session.uri, request.offset, data)
        return WriteChunkResponse(bytesWritten = data.size)
    }

    fun handleWriteClose(request: WriteCloseRequest): WriteCloseResponse {
        val session = sessionManager.get(request.transferId)
        val handler = registry.resolve(session.uri)
        var verified: Boolean? = null
        if (request.hashAlgorithm != null && request.expectedHash != null) {
            verified = handler.verifyHash(session.uri, request.hashAlgorithm, request.expectedHash)
            if (verified != true) {
                throw FteException(FteErrorCodes.HASH_MISMATCH, "Hash verification failed for ${session.uri}")
            }
        }
        handler.close(session.uri)
        sessionManager.remove(session.id)
        return WriteCloseResponse(verified = verified)
    }

    // ── Abort ──

    fun handleAbort(request: AbortRequest) {
        val session = try {
            sessionManager.get(request.transferId)
        } catch (e: FteException) {
            return
        }
        registry.resolve(session.uri).close(session.uri)
        sessionManager.remove(session.id)
    }

    fun shutdown() = sessionManager.shutdown()
}
