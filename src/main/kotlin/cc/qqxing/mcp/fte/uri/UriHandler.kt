package cc.qqxing.mcp.fte.uri

import cc.qqxing.mcp.fte.protocol.FteException
import cc.qqxing.mcp.fte.protocol.FteErrorCodes
import java.io.RandomAccessFile
import java.io.File
import java.net.URI

// ── Interface ──

/**
 * Pluggable handler for a URI scheme (e.g. "file", "content", "s3").
 * Throw [FteException] with an [FteErrorCodes] code for protocol-level errors.
 */
interface UriHandler {
    val scheme: String
    fun getSize(uri: String): Long
    fun readChunk(uri: String, offset: Long, length: Int): ByteArray
    fun writeChunk(uri: String, offset: Long, data: ByteArray)
    fun close(uri: String)
    fun verifyHash(uri: String, algorithm: String, expected: String): Boolean = false
}

// ── Exception ──

class FteUriException(
    fteErrorCode: Int,
    message: String,
    cause: Throwable? = null,
) : FteException(fteErrorCode, message, cause)

// ── Registry ──

class UriRegistry {
    private val handlers = mutableMapOf<String, UriHandler>()

    fun register(handler: UriHandler) { handlers[handler.scheme] = handler }

    fun resolve(uri: String): UriHandler {
        val scheme = URI(uri).scheme ?: "file"
        return handlers[scheme] ?: throw FteException(
            FteErrorCodes.URI_NOT_ALLOWED,
            "Unsupported URI scheme: $scheme"
        )
    }
}

// ── Default file:// handler ──

class LocalFileHandler(
    private val sandboxRoots: List<String>,
) : UriHandler {
    override val scheme = "file"

    private fun resolvePath(uri: String): String {
        val parsed = URI(uri)
        require(parsed.scheme == "file")
        val path = parsed.path

        require(".." !in path.split("/")) {
            "Path traversal detected in URI: $uri"
        }

        val file = File(path).canonicalFile
        val allowed = sandboxRoots.any { root ->
            val rootFile = File(root).canonicalFile
            file.toPath().startsWith(rootFile.toPath())
        }

        require(allowed) {
            "URI not within sandbox: $uri (resolved to ${file.absolutePath})"
        }

        return file.absolutePath
    }

    override fun getSize(uri: String): Long {
        val resolved = resolvePath(uri)
        val file = File(resolved)
        if (!file.exists()) throw FteException(FteErrorCodes.FILE_NOT_FOUND, "File not found: $uri")
        if (!file.canRead()) throw FteException(FteErrorCodes.PERMISSION_DENIED, "Cannot read: $uri")
        return file.length()
    }

    override fun readChunk(uri: String, offset: Long, length: Int): ByteArray {
        val resolved = resolvePath(uri)
        RandomAccessFile(resolved, "r").use { raf ->
            raf.seek(offset)
            val buffer = ByteArray(length)
            val bytesRead = raf.read(buffer)
            return if (bytesRead < length) buffer.copyOf(bytesRead.coerceAtLeast(0)) else buffer
        }
    }

    override fun writeChunk(uri: String, offset: Long, data: ByteArray) {
        val resolved = resolvePath(uri)
        val parentDir = File(resolved).parentFile
        if (parentDir != null && !parentDir.exists()) parentDir.mkdirs()
        RandomAccessFile(resolved, "rw").use { raf ->
            raf.seek(offset)
            raf.write(data)
        }
    }

    override fun close(uri: String) { /* stateless */ }

    override fun verifyHash(uri: String, algorithm: String, expected: String): Boolean {
        if (algorithm.lowercase() != "sha256") return false
        val resolved = resolvePath(uri)
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        File(resolved).inputStream().use { input ->
            val buffer = ByteArray(8192)
            var read: Int
            while (input.read(buffer).also { read = it } >= 0) {
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == expected
    }
}
