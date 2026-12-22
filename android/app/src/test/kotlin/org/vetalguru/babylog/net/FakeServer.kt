package org.vetalguru.babylog.net

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress

/** A tiny HTTP server on localhost that records requests and plays answers. */
class FakeServer : AutoCloseable {
    data class Request(val method: String, val path: String, val auth: String?, val contentType: String?, val body: String) {
        /** The body as sent, for binary uploads. */
        var bytes: ByteArray = ByteArray(0)
    }

    class Answer(val status: Int, val bytes: ByteArray, val contentType: String)

    val requests = mutableListOf<Request>()
    val answers = ArrayDeque<Answer>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    init {
        server.createContext("/") { ex ->
            val bytes = ex.requestBody.readBytes()
            synchronized(requests) {
                requests += Request(
                    ex.requestMethod,
                    ex.requestURI.path,
                    ex.requestHeaders.getFirst("Authorization"),
                    ex.requestHeaders.getFirst("Content-Type"),
                    bytes.toString(Charsets.UTF_8),
                ).also { it.bytes = bytes }
            }
            val a = synchronized(answers) { answers.removeFirstOrNull() }
                ?: Answer(500, "{\"error\":\"internal\"}".toByteArray(), "application/json")
            ex.responseHeaders.add("Content-Type", a.contentType)
            if (a.bytes.isEmpty()) {
                ex.sendResponseHeaders(a.status, -1)
                ex.close()
            } else {
                ex.sendResponseHeaders(a.status, a.bytes.size.toLong())
                ex.responseBody.use { it.write(a.bytes) }
            }
        }
        server.start()
    }

    val url: String get() = "http://127.0.0.1:${server.address.port}"

    fun answer(status: Int, body: String) {
        answers.addLast(Answer(status, body.toByteArray(Charsets.UTF_8), "application/json"))
    }

    fun answerBytes(status: Int, bytes: ByteArray, contentType: String = "image/jpeg") {
        answers.addLast(Answer(status, bytes, contentType))
    }

    override fun close() = server.stop(0)
}
