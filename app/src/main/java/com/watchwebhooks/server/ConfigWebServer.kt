package com.watchwebhooks.server

import com.watchwebhooks.data.GroupConfig
import com.watchwebhooks.data.WebhookItem
import com.watchwebhooks.data.WebhookRepository
import com.watchwebhooks.network.WebhookClient
import com.watchwebhooks.network.WebhookResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

class ConfigWebServer(
    private val repository: WebhookRepository,
    private val webhookClient: WebhookClient,
    private val port: Int = DEFAULT_PORT
) {
    private var serverSocket: ServerSocket? = null
    private var scope: CoroutineScope? = null
    private var acceptJob: Job? = null

    val isRunning: Boolean
        get() = serverSocket?.isClosed == false

    fun start(): Int {
        if (isRunning) return serverSocket?.localPort ?: port
        val socket = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(port))
        }
        serverSocket = socket
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = serverScope
        acceptJob = serverScope.launch {
            while (isActive && !socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                launch { handleClient(client) }
            }
        }
        return socket.localPort
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        scope?.cancel()
        scope = null
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 10_000
            val input = BufferedInputStream(s.getInputStream())
            val output = s.getOutputStream()

            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val rawTarget = parts[1]
            val path = rawTarget.substringBefore("?")
            val query = parseQuery(rawTarget.substringAfter("?", ""))

            var contentLength = 0
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val key = line.substring(0, colon).trim()
                    val value = line.substring(colon + 1).trim()
                    if (key.equals("Content-Length", ignoreCase = true)) {
                        contentLength = value.toIntOrNull() ?: 0
                    }
                }
            }

            val body = if (contentLength in 1..MAX_BODY_BYTES) {
                val buf = ByteArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val n = input.read(buf, read, contentLength - read)
                    if (n <= 0) break
                    read += n
                }
                String(buf, 0, read, StandardCharsets.UTF_8)
            } else {
                ""
            }

            try {
                route(method, path, query, body, output)
            } catch (e: IllegalArgumentException) {
                sendJson(output, 400, JSONObject().put("error", e.message ?: "Bad request"))
            } catch (e: Exception) {
                sendJson(output, 500, JSONObject().put("error", e.message ?: "Server error"))
            }
        }
    }

    private suspend fun route(
        method: String,
        path: String,
        query: Map<String, String>,
        body: String,
        output: OutputStream
    ) {
        when {
            method == "GET" && path == "/" -> {
                sendHtml(output, 200, WEB_UI_HTML)
            }

            method == "GET" && path == "/api/webhooks" -> {
                sendRawJson(output, 200, repository.exportJson())
            }

            method == "POST" && path == "/api/webhooks" -> {
                val item = WebhookItem.fromJson(JSONObject(body))
                repository.upsert(item)
                sendJson(output, 200, item.toJson())
            }

            method == "POST" && path == "/api/webhooks/move" -> {
                val obj = JSONObject(body)
                val id = obj.getString("id")
                val delta = obj.getInt("delta")
                repository.move(id, delta)
                sendRawJson(output, 200, repository.exportJson())
            }

            method == "DELETE" && path == "/api/webhooks" -> {
                val id = query["id"] ?: throw IllegalArgumentException("Missing id")
                repository.delete(id)
                sendJson(output, 200, JSONObject().put("deleted", id))
            }

            method == "POST" && path == "/api/webhooks/import" -> {
                val count = repository.importJson(body).getOrThrow()
                sendJson(output, 200, JSONObject().put("imported", count))
            }

            method == "GET" && path == "/api/groups" -> {
                sendRawJson(output, 200, repository.exportGroupsJson())
            }

            method == "POST" && path == "/api/groups" -> {
                val group = GroupConfig.fromJson(JSONObject(body))
                repository.upsertGroup(group)
                sendJson(output, 200, group.toJson())
            }

            method == "DELETE" && path == "/api/groups" -> {
                val name = query["name"] ?: throw IllegalArgumentException("Missing name")
                repository.deleteGroup(name)
                sendJson(output, 200, JSONObject().put("deleted", name))
            }

            method == "POST" && path == "/api/webhooks/test" -> {
                val id = query["id"] ?: throw IllegalArgumentException("Missing id")
                val item = repository.webhooks.value.firstOrNull { it.id == id }
                    ?: throw IllegalArgumentException("Webhook not found")
                val result = webhookClient.trigger(item)
                val json = when (result) {
                    is WebhookResult.Success -> JSONObject()
                        .put("ok", true)
                        .put("code", result.code)
                        .put("elapsedMs", result.elapsedMs)

                    is WebhookResult.Failure -> JSONObject()
                        .put("ok", false)
                        .put("message", result.message)
                        .put("code", result.code)
                }
                sendJson(output, 200, json)
            }

            else -> {
                sendJson(output, 404, JSONObject().put("error", "Not found"))
            }
        }
    }

    private fun readLine(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (baos.size() == 0) null else baos.toString(StandardCharsets.UTF_8.name())
            }
            if (b == '\n'.code) break
            if (b != '\r'.code) baos.write(b)
        }
        return baos.toString(StandardCharsets.UTF_8.name())
    }

    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        return raw.split("&").mapNotNull { pair ->
            val eq = pair.indexOf('=')
            if (eq <= 0) null
            else {
                val k = URLDecoder.decode(pair.substring(0, eq), "UTF-8")
                val v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
                k to v
            }
        }.toMap()
    }

    private fun sendHtml(output: OutputStream, status: Int, html: String) {
        sendResponse(output, status, "text/html; charset=utf-8", html.toByteArray(StandardCharsets.UTF_8))
    }

    private fun sendJson(output: OutputStream, status: Int, json: JSONObject) {
        sendRawJson(output, status, json.toString())
    }

    private fun sendRawJson(output: OutputStream, status: Int, json: String) {
        sendResponse(output, status, "application/json; charset=utf-8", json.toByteArray(StandardCharsets.UTF_8))
    }

    private fun sendResponse(output: OutputStream, status: Int, contentType: String, bytes: ByteArray) {
        val reason = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            404 -> "Not Found"
            else -> "Internal Server Error"
        }
        val headers = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(StandardCharsets.US_ASCII)
        output.write(headers)
        output.write(bytes)
        output.flush()
    }

    companion object {
        const val DEFAULT_PORT = 8080
        private const val MAX_BODY_BYTES = 512 * 1024

        private val WEB_UI_HTML: String by lazy {
            ConfigWebServer::class.java.getResourceAsStream("/config.html")
                ?.bufferedReader(StandardCharsets.UTF_8)
                ?.use { it.readText() }
                ?: "<html><body><h1>Config UI missing</h1></body></html>"
        }
    }
}
