package com.watchwebhooks.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WebhookItemTest {

    @Test
    fun roundTripSerializationPreservesFields() {
        val original = listOf(
            WebhookItem(
                id = "1",
                name = "Wake PC",
                url = "http://192.168.1.50:8123/api/webhook/wake_pc",
                method = HttpMethod.POST,
                body = "{\"target\":\"desktop\"}",
                icon = "power",
                color = "amber",
                group = "PC",
                allowInsecureTls = true
            ),
            WebhookItem(
                id = "2",
                name = "Lights Off",
                url = "https://ha.example.com/api/webhook/lights_off",
                method = HttpMethod.GET,
                icon = "light"
            )
        )

        val json = WebhookItem.listToJson(original)
        val parsed = WebhookItem.listFromJson(json)
        assertEquals(original, parsed)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonHttpUrl() {
        WebhookItem.fromJson(
            org.json.JSONObject()
                .put("name", "Bad")
                .put("url", "ftp://example.com/hook")
        )
    }
}
