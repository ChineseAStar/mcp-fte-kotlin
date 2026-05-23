package cc.qqxing.mcp.fte.engine

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.UUID

/**
 * A single transfer session (read or write).
 */
data class TransferSession(
    val id: String = UUID.randomUUID().toString(),
    val uri: String,
    val direction: Direction,
    val totalSize: Long = -1,
    val createdAt: Long = System.currentTimeMillis(),
    @Volatile var lastActivity: Long = System.currentTimeMillis(),
) {
    enum class Direction { READ, WRITE }

    fun touch() {
        lastActivity = System.currentTimeMillis()
    }

    fun isExpired(ttlSeconds: Long): Boolean {
        return System.currentTimeMillis() - lastActivity > ttlSeconds * 1000
    }
}

/**
 * Manages active transfer sessions with TTL-based cleanup.
 * Thread-safe.
 */
class SessionManager(
    val ttlSeconds: Long = 300,
) {
    private val sessions = ConcurrentHashMap<String, TransferSession>()
    private val cleanupExecutor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "fte-session-cleanup").apply { isDaemon = true }
    }

    init {
        // Run cleanup every 30 seconds
        cleanupExecutor.scheduleWithFixedDelay(
            { purgeExpired() },
            30, 30, TimeUnit.SECONDS
        )
    }

    fun create(uri: String, direction: TransferSession.Direction, totalSize: Long = -1): TransferSession {
        val session = TransferSession(uri = uri, direction = direction, totalSize = totalSize)
        sessions[session.id] = session
        return session
    }

    fun get(id: String): TransferSession {
        return sessions[id]?.also { session ->
            if (session.isExpired(ttlSeconds)) {
                sessions.remove(id)
                throw cc.qqxing.mcp.fte.protocol.FteException(
                    cc.qqxing.mcp.fte.protocol.FteErrorCodes.SESSION_EXPIRED,
                    "Session $id has expired"
                )
            }
            session.touch()
        } ?: throw cc.qqxing.mcp.fte.protocol.FteException(
            cc.qqxing.mcp.fte.protocol.FteErrorCodes.TRANSFER_NOT_FOUND,
            "Transfer session not found: $id"
        )
    }

    fun remove(id: String) {
        sessions.remove(id)
    }

    fun purgeExpired() {
        val it = sessions.entries.iterator()
        while (it.hasNext()) {
            val (id, session) = it.next()
            if (session.isExpired(ttlSeconds)) {
                it.remove()
            }
        }
    }

    fun shutdown() {
        cleanupExecutor.shutdown()
        sessions.clear()
    }
}
