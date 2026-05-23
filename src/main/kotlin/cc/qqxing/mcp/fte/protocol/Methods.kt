package cc.qqxing.mcp.fte.protocol

/**
 * Extension identifier registered in capabilities.experimental.
 */
const val EXTENSION_ID = "cc.qqxing/file-transfer"

/**
 * JSON-RPC method names for the File Transfer Extension.
 */
object Methods {
    const val READ_INIT = "$EXTENSION_ID/read/init"
    const val READ_CHUNK = "$EXTENSION_ID/read/chunk"
    const val READ_CLOSE = "$EXTENSION_ID/read/close"

    const val WRITE_INIT = "$EXTENSION_ID/write/init"
    const val WRITE_CHUNK = "$EXTENSION_ID/write/chunk"
    const val WRITE_CLOSE = "$EXTENSION_ID/write/close"

    const val ABORT = "$EXTENSION_ID/abort"

    /** Returns true if the given method name belongs to this extension. */
    fun isFteMethod(method: String): Boolean =
        method.startsWith("$EXTENSION_ID/")
}
