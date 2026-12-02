package com.watchwebhooks.server

import com.watchwebhooks.data.GroupConfig
import com.watchwebhooks.data.WebhookItem
import com.watchwebhooks.data.WebhookRepository
import com.watchwebhooks.network.WebhookClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ConfigWebServerTest {

    private class InMemoryRepo : WebhookRepository {
        private val _webhooks = MutableStateFlow<List<WebhookItem>>(emptyList())
        override val webhooks: StateFlow<List<WebhookItem>> = _webhooks.asStateFlow()

        private val _groups = MutableStateFlow<List<GroupConfig>>(emptyList())
        override val groups: StateFlow<List<GroupConfig>> = _groups.asStateFlow()

        override fun upsert(item: WebhookItem) {
            val list = _webhooks.value.toMutableList()
            val idx = list.indexOfFirst { it.id == item.id }
            if (idx >= 0) list[idx] = item else list.add(item)
            _webhooks.value = list
        }

        override fun delete(id: String) {
            _webhooks.value = _webhooks.value.filterNot { it.id == id }
        }

        override fun move(id: String, delta: Int) {
            val list = _webhooks.value.toMutableList()
            val idx = list.indexOfFirst { it.id == id }
            if (idx < 0) return
            val target = (idx + delta).coerceIn(0, list.lastIndex)
            val item = list.removeAt(idx)
            list.add(target, item)
            _webhooks.value = list
        }

        override fun replaceAll(items: List<WebhookItem>) {
            _webhooks.value = items
        }

        override fun exportJson(): String = WebhookItem.listToJson(_webhooks.value)

        override fun importJson(raw: String): Result<Int> = runCatching {
            val items = WebhookItem.listFromJson(raw)
            _webhooks.value = items
            items.size
        }

        override fun upsertGroup(group: GroupConfig) {
            val list = _groups.value.toMutableList()
            val idx = list.indexOfFirst { it.name.equals(group.name, ignoreCase = true) }
            if (idx >= 0) list[idx] = group else list.add(group)
            _groups.value = list
        }

        override fun deleteGroup(name: String) {
            _groups.value = _groups.value.filterNot { it.name.equals(name, ignoreCase = true) }
        }

        override fun exportGroupsJson(): String = GroupConfig.listToJson(_groups.value)
    }

    private lateinit var repo: InMemoryRepo
    private lateinit var server: ConfigWebServer
    private lateinit var targetServer: MockWebServer
    private var port: Int = 0
    private val http = OkHttpClient()

    @Before
    fun setUp() {
        repo = InMemoryRepo()
        targetServer = MockWebServer().apply { start() }
        server = ConfigWebServer(repo, WebhookClient(), port = 0)
        port = server.start()
    }

    @After
    fun tearDown() {
        server.stop()
        targetServer.shutdown()
    }

    @Test
    fun servesHtmlAndCrudEndpoints() {
        val htmlRes = http.newCall(Request.Builder().url("http://127.0.0.1:$port/").build()).execute()
        assertEquals(200, htmlRes.code)
        assertTrue(htmlRes.body!!.string().contains("Watch Webhooks"))

        val hookUrl = targetServer.url("/api/webhook/wake").toString()
        val payload = JSONObject()
            .put("id", "wake-1")
            .put("name", "Wake PC")
            .put("url", hookUrl)
            .put("method", "POST")
            .toString()

        val createRes = http.newCall(
            Request.Builder()
                .url("http://127.0.0.1:$port/api/webhooks")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
        ).execute()
        assertEquals(200, createRes.code)
        assertEquals(1, repo.webhooks.value.size)

        targetServer.enqueue(MockResponse().setResponseCode(200))
        val testRes = http.newCall(
            Request.Builder()
                .url("http://127.0.0.1:$port/api/webhooks/test?id=wake-1")
                .post(ByteArray(0).toRequestBody(null))
                .build()
        ).execute()
        val testJson = JSONObject(testRes.body!!.string())
        assertTrue(testJson.getBoolean("ok"))
        assertEquals(200, testJson.getInt("code"))

        val listRes = http.newCall(Request.Builder().url("http://127.0.0.1:$port/api/webhooks").build()).execute()
        val arr = JSONArray(listRes.body!!.string())
        assertEquals(1, arr.length())

        val delRes = http.newCall(
            Request.Builder()
                .url("http://127.0.0.1:$port/api/webhooks?id=wake-1")
                .delete()
                .build()
        ).execute()
        assertEquals(200, delRes.code)
        assertEquals(0, repo.webhooks.value.size)
    }
}
