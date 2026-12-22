package org.vetalguru.babylog.net

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress

/** A tiny HTTP server on localhost that records requests and plays answers. */
class FakeServer : AutoCloseable {
    data class Request(val method: String, val path: String, val auth: String?, val contentType: String?, val body: String)
    data class Answer(val status: Int, val body: String)

    val requests = mutableListOf<Request>()
    val answers = ArrayDeque<Answer>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    init {
        server.createContext("/") { ex ->
            val body = ex.requestBody.readBytes().toString(Charsets.UTF_8)
            synchronized(requests) {
                requests += Request(
                    ex.requestMethod,
                    ex.requestURI.path,
                    ex.requestHeaders.getFirst("Authorization"),
                    ex.requestHeaders.getFirst("Content-Type"),
                    body,
                )
            }
            val a = synchronized(answers) { answers.removeFirstOrNull() } ?: Answer(500, "{\"error\":\"internal\"}")
            val bytes = a.body.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(a.status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    val url: String get() = "http://127.0.0.1:${server.address.port}"

    fun answer(status: Int, body: String) {
        answers.addLast(Answer(status, body))
    }

    override fun close() = server.stop(0)
}
