package cc.qqxing.mcp.fte.protocol

/**
 * Base exception for FTE operations. Thrown by SDK and UriHandler implementations
 * to signal protocol-level errors with a specific JSON-RPC error code.
 */
open class FteException(
    val fteErrorCode: Int,
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
