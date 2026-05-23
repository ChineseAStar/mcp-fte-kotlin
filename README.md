# mcp-fte-kotlin

MCP File Transfer Extension — Kotlin/JVM Server extension.

Chunk-based file transfer between MCP servers. Transport-layer interception,
URI-driven I/O, pluggable scheme handlers.

> **Note**: This package provides **Server-side** integration only. Client-side
> orchestration is available via the TypeScript package
> ([mcp-fte](https://github.com/chineseastar/mcp-fte)).

## Install

```kotlin
// build.gradle.kts
dependencies {
    implementation("cc.qqxing:mcp-fte-kotlin:1.0.0")
}
```

## Server Extension

```kotlin
import cc.qqxing.mcp.fte.server.FteServer
import cc.qqxing.mcp.fte.server.FteConfig

val config = FteConfig(
    sandbox = listOf("/data/local/tmp"),   // enable file:// for this directory
    // sandbox = listOf("/"),             // enable file:// for entire filesystem
    // sandbox = emptyList(),             // disable file:// entirely (default)
    customHandlers = mapOf("content" to MyContentHandler()),
)

// before creating Server
val caps = FteServer.augmentCapabilities(myCapabilities, config)
val server = Server(serverInfo, ServerOptions(caps))

// wrap transport to intercept FTE methods
val transport = FteServer.wrapTransport(originalTransport, config)
server.connect(transport)
```

## Sandbox & Security

| `sandbox` | file:// access |
|-----------|----------------|
| `emptyList()` (default) | none — file:// is disabled |
| `listOf("/data")` | only `/data` and its subdirectories |
| `listOf("/")` | entire filesystem (use only in dev/test) |
| `listOf("/data", "/tmp")` | multiple roots |

Path traversal (`..`) is always rejected regardless of sandbox setting.

## Custom URI Schemes

Implement `UriHandler` for any scheme beyond `file://`. Throw `FteException`
with an `FteErrorCodes` code to signal protocol errors.

```kotlin
import cc.qqxing.mcp.fte.uri.UriHandler
import cc.qqxing.mcp.fte.protocol.FteException
import cc.qqxing.mcp.fte.protocol.FteErrorCodes

class S3Handler(private val s3Client: S3Client) : UriHandler {
    override val scheme = "s3"

    override fun getSize(uri: String): Long {
        // parse bucket/key from s3://bucket/key
        // return s3Client.headObject(...).contentLength()
    }
    override fun readChunk(uri: String, offset: Long, length: Int): ByteArray {
        // val range = "bytes=$offset-${offset + length - 1}"
        // return s3Client.getObject(...).readAllBytes()
    }
    override fun writeChunk(uri: String, offset: Long, data: ByteArray) {
        // multipart upload or random-access write
    }
    override fun close(uri: String) {}
}
```

## Access Control (Business Layer)

Apply custom rules inside your `UriHandler`. Throw `FteException` with an
`FteErrorCodes` code — the transport wrapper converts it to a standard
JSON-RPC error without crashing the server.

```kotlin
override fun readChunk(uri: String, offset: Long, length: Int): ByteArray {
    // block by extension
    if (uri.endsWith(".abc")) {
        throw FteException(FteErrorCodes.PERMISSION_DENIED, "Forbidden: .abc files")
    }
    // time-based restrictions
    if (LocalTime.now().hour > 18) {
        throw FteException(FteErrorCodes.PERMISSION_DENIED, "Read not allowed after 18:00")
    }
    // normal read
    return ...
}
```

## Windows

`file://` URI on Windows: `file:///C:/data/local/tmp/file.bin`

Sandbox config: `sandbox = listOf("C:\\data")` or `sandbox = listOf("C:/data")`

Sandbox comparison is case-insensitive on Windows via `File.canonicalFile`.

## Protocol

Extension ID: `cc.qqxing/file-transfer`

Full spec: [PROTOCOL.md](https://github.com/chineseastar/mcp-fte/blob/main/docs/spec/PROTOCOL.md)

## License

MIT
