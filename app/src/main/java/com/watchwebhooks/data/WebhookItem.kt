package com.watchwebhooks.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class HttpMethod {
    POST,
    GET;

    companion object {
        fun fromString(value: String?): HttpMethod =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: POST
    }
}

enum class WebhookColor(
    val key: String,
    val containerArgb: Int,
    val accentArgb: Int
) {
    SLATE("slate", 0xFF1A1D21.toInt(), 0xFF4FC3F7.toInt()),
    BLUE("blue", 0xFF102A43.toInt(), 0xFF64B5F6.toInt()),
    AMBER("amber", 0xFF33240B.toInt(), 0xFFFFD54F.toInt()),
    GREEN("green", 0xFF102E1C.toInt(), 0xFF81C784.toInt()),
    RED("red", 0xFF361418.toInt(), 0xFFFF8A80.toInt()),
    PURPLE("purple", 0xFF28183B.toInt(), 0xFFCE93D8.toInt()),
    TEAL("teal", 0xFF0D2E2E.toInt(), 0xFF4DB6AC.toInt()),
    PINK("pink", 0xFF381629.toInt(), 0xFFF48FB1.toInt());

    companion object {
        fun fromKey(key: String?): WebhookColor =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: SLATE
    }
}

data class WebhookItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val url: String,
    val method: HttpMethod = HttpMethod.POST,
    val body: String = "",
    val icon: String = "bolt",
    val color: String = "slate",
    val group: String = "",
    val allowInsecureTls: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("url", url)
        put("method", method.name)
        put("body", body)
        put("icon", icon)
        put("color", color)
        put("group", group)
        put("allowInsecureTls", allowInsecureTls)
    }

    companion object {
        fun fromJson(obj: JSONObject): WebhookItem {
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val name = obj.optString("name").trim()
            val url = obj.optString("url").trim()
            require(name.isNotEmpty()) { "Webhook name cannot be empty" }
            require(url.startsWith("http://") || url.startsWith("https://")) {
                "Webhook URL must start with http:// or https://"
            }
            return WebhookItem(
                id = id,
                name = name,
                url = url,
                method = HttpMethod.fromString(obj.optString("method")),
                body = obj.optString("body", ""),
                icon = obj.optString("icon").ifBlank { "bolt" },
                color = WebhookColor.fromKey(obj.optString("color")).key,
                group = obj.optString("group", "").trim(),
                allowInsecureTls = obj.optBoolean("allowInsecureTls", false)
            )
        }

        fun listToJson(items: List<WebhookItem>): String {
            val array = JSONArray()
            items.forEach { array.put(it.toJson()) }
            return array.toString(2)
        }

        fun listFromJson(raw: String): List<WebhookItem> {
            val array = JSONArray(raw)
            return buildList(array.length()) {
                for (i in 0 until array.length()) {
                    add(fromJson(array.getJSONObject(i)))
                }
            }
        }
    }
}

enum class GroupLayout(val key: String) {
    HONEYCOMB("honeycomb"),
    ROW("row");

    companion object {
        fun fromKey(key: String?): GroupLayout =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: HONEYCOMB
    }
}

data class GroupConfig(
    val name: String,
    val icon: String = "folder",
    val color: String = "slate",
    val layout: GroupLayout = GroupLayout.HONEYCOMB
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("icon", icon)
        put("color", color)
        put("layout", layout.key)
    }

    companion object {
        fun fromJson(obj: JSONObject): GroupConfig {
            val name = obj.optString("name").trim()
            require(name.isNotEmpty()) { "Group name cannot be empty" }
            return GroupConfig(
                name = name,
                icon = obj.optString("icon").ifBlank { "folder" },
                color = WebhookColor.fromKey(obj.optString("color")).key,
                layout = GroupLayout.fromKey(obj.optString("layout"))
            )
        }

        fun listToJson(groups: List<GroupConfig>): String {
            val array = JSONArray()
            groups.forEach { array.put(it.toJson()) }
            return array.toString(2)
        }

        fun listFromJson(raw: String): List<GroupConfig> {
            val array = JSONArray(raw)
            return buildList(array.length()) {
                for (i in 0 until array.length()) {
                    add(fromJson(array.getJSONObject(i)))
                }
            }
        }
    }
}
