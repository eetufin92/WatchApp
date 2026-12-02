package com.watchwebhooks.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface WebhookRepository {
    val webhooks: StateFlow<List<WebhookItem>>
    val groups: StateFlow<List<GroupConfig>>
    fun upsert(item: WebhookItem)
    fun delete(id: String)
    fun move(id: String, delta: Int)
    fun replaceAll(items: List<WebhookItem>)
    fun exportJson(): String
    fun importJson(raw: String): Result<Int>
    fun upsertGroup(group: GroupConfig)
    fun deleteGroup(name: String)
    fun exportGroupsJson(): String
}

class SharedPreferencesWebhookRepository(
    context: Context,
    prefsName: String = "watch_webhooks_prefs"
) : WebhookRepository {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    private val _webhooks = MutableStateFlow(loadInitial())
    override val webhooks: StateFlow<List<WebhookItem>> = _webhooks.asStateFlow()

    private val _groups = MutableStateFlow(loadInitialGroups())
    override val groups: StateFlow<List<GroupConfig>> = _groups.asStateFlow()

    private fun loadInitial(): List<WebhookItem> {
        if (!prefs.contains(KEY_WEBHOOKS)) {
            val defaults = defaultWebhooks()
            save(defaults)
            return defaults
        }
        val raw = prefs.getString(KEY_WEBHOOKS, "[]") ?: "[]"
        return runCatching { WebhookItem.listFromJson(raw) }.getOrDefault(emptyList())
    }

    private fun loadInitialGroups(): List<GroupConfig> {
        val raw = prefs.getString(KEY_GROUPS, "[]") ?: "[]"
        return runCatching { GroupConfig.listFromJson(raw) }.getOrDefault(emptyList())
    }

    @Synchronized
    override fun upsert(item: WebhookItem) {
        val current = _webhooks.value.toMutableList()
        val index = current.indexOfFirst { it.id == item.id }
        if (index >= 0) {
            current[index] = item
        } else {
            current.add(item)
        }
        save(current)
        _webhooks.value = current
    }

    @Synchronized
    override fun delete(id: String) {
        val updated = _webhooks.value.filterNot { it.id == id }
        save(updated)
        _webhooks.value = updated
    }

    @Synchronized
    override fun move(id: String, delta: Int) {
        val current = _webhooks.value.toMutableList()
        val index = current.indexOfFirst { it.id == id }
        if (index < 0) return
        val target = (index + delta).coerceIn(0, current.lastIndex)
        if (target == index) return
        val item = current.removeAt(index)
        current.add(target, item)
        save(current)
        _webhooks.value = current
    }

    @Synchronized
    override fun replaceAll(items: List<WebhookItem>) {
        save(items)
        _webhooks.value = items
    }

    override fun exportJson(): String = WebhookItem.listToJson(_webhooks.value)

    override fun importJson(raw: String): Result<Int> = runCatching {
        val parsed = WebhookItem.listFromJson(raw)
        replaceAll(parsed)
        parsed.size
    }

    @Synchronized
    override fun upsertGroup(group: GroupConfig) {
        val current = _groups.value.toMutableList()
        val idx = current.indexOfFirst { it.name.equals(group.name, ignoreCase = true) }
        if (idx >= 0) current[idx] = group else current.add(group)
        saveGroups(current)
        _groups.value = current
    }

    @Synchronized
    override fun deleteGroup(name: String) {
        val updated = _groups.value.filterNot { it.name.equals(name, ignoreCase = true) }
        saveGroups(updated)
        _groups.value = updated
    }

    override fun exportGroupsJson(): String = GroupConfig.listToJson(_groups.value)

    private fun save(items: List<WebhookItem>) {
        prefs.edit().putString(KEY_WEBHOOKS, WebhookItem.listToJson(items)).apply()
        requestTileUpdate()
    }

    private fun saveGroups(groups: List<GroupConfig>) {
        prefs.edit().putString(KEY_GROUPS, GroupConfig.listToJson(groups)).apply()
        requestTileUpdate()
    }

    private fun requestTileUpdate() {
        runCatching {
            androidx.wear.tiles.TileService.getUpdater(appContext)
                .requestUpdate(com.watchwebhooks.tile.WebhookTileService::class.java)
        }
    }

    companion object {
        private const val KEY_WEBHOOKS = "webhooks_json"
        private const val KEY_GROUPS = "groups_json"

        fun defaultWebhooks(): List<WebhookItem> = listOf(
            WebhookItem(
                id = "example-wake-pc",
                name = "Wake PC",
                url = "http://192.168.1.100:8123/api/webhook/wake_pc",
                method = HttpMethod.POST,
                icon = "power"
            ),
            WebhookItem(
                id = "example-lights-off",
                name = "Lights Off",
                url = "http://192.168.1.100:8123/api/webhook/lights_off",
                method = HttpMethod.POST,
                icon = "light"
            )
        )
    }
}
