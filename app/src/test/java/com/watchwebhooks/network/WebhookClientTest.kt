package com.watchwebhooks.network

import com.watchwebhooks.data.HttpMethod
import com.watchwebhooks.data.WebhookItem
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WebhookClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: WebhookClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = WebhookClient()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun triggersPostWebhookWithOptionalBody() = runTest {
        server.enqueue(MockResponse().setResponseCode(200))
        val item = WebhookItem(
            name = "Wake PC",
            url = server.url("/api/webhook/wake_pc").toString(),
            method = HttpMethod.POST,
            body = "{\"mac\":\"AA:BB:CC\"}"
        )

        val result = client.trigger(item)
        assertTrue(result is WebhookResult.Success)
        assertEquals(200, (result as WebhookResult.Success).code)

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/api/webhook/wake_pc", recorded.path)
        assertEquals("{\"mac\":\"AA:BB:CC\"}", recorded.body.readUtf8())
    }

    @Test
    fun triggersGetWebhookAndReportsHttpFailure() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        val item = WebhookItem(
            name = "Missing",
            url = server.url("/api/webhook/missing").toString(),
            method = HttpMethod.GET
        )

        val result = client.trigger(item)
        assertTrue(result is WebhookResult.Failure)
        val failure = result as WebhookResult.Failure
        assertEquals(404, failure.code)
        assertEquals("HTTP 404", failure.message)
    }
}
