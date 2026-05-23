package cc.qqxing.mcp.fte.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class FteCapabilities(
    @SerialName("supported_schemes") val supportedSchemes: List<String> = listOf("file"),
    @SerialName("max_chunk_size") val maxChunkSize: Int? = null,
)

// ── Read ──

@Serializable
data class ReadInitRequest(val uri: String)

@Serializable
data class ReadInitResponse(
    @SerialName("transfer_id") val transferId: String,
    @SerialName("total_size") val totalSize: Long,
    val ttl: Long,
)

@Serializable
data class ReadChunkRequest(
    @SerialName("transfer_id") val transferId: String,
    val offset: Long,
    val length: Int,
)

@Serializable
data class ReadChunkResponse(
    val data: String,
    val eof: Boolean,
)

@Serializable
data class ReadCloseRequest(@SerialName("transfer_id") val transferId: String)

// ── Write ──

@Serializable
data class WriteInitRequest(
    val uri: String,
    @SerialName("expected_size") val expectedSize: Long? = null,
    val force: Boolean = false,
)

@Serializable
data class WriteInitResponse(
    @SerialName("transfer_id") val transferId: String,
    val ttl: Long,
)

@Serializable
data class WriteChunkRequest(
    @SerialName("transfer_id") val transferId: String,
    val offset: Long,
    val data: String,
)

@Serializable
data class WriteChunkResponse(
    @SerialName("bytes_written") val bytesWritten: Int,
)

@Serializable
data class WriteCloseRequest(
    @SerialName("transfer_id") val transferId: String,
    @SerialName("hash_algorithm") val hashAlgorithm: String? = null,
    @SerialName("expected_hash") val expectedHash: String? = null,
)

@Serializable
data class WriteCloseResponse(
    val verified: Boolean? = null,
)

// ── Shared ──

@Serializable
data class AbortRequest(@SerialName("transfer_id") val transferId: String)

// ── Error codes ──

object FteErrorCodes {
    const val TRANSFER_NOT_FOUND = -32000
    const val URI_NOT_ALLOWED = -32001
    const val INVALID_OFFSET = -32002
    const val SESSION_EXPIRED = -32003
    const val HASH_MISMATCH = -32004
    const val FILE_NOT_FOUND = -32005
    const val PERMISSION_DENIED = -32006
    const val WRITE_CONFLICT = -32007
}
