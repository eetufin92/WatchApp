package com.watchwebhooks.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.watchwebhooks.data.SharedPreferencesWebhookRepository
import com.watchwebhooks.data.WebhookItem
import com.watchwebhooks.data.WebhookRepository
import com.watchwebhooks.network.WebhookClient
import com.watchwebhooks.network.WebhookResult
import com.watchwebhooks.server.ConfigWebServer
import com.watchwebhooks.server.WifiConfigHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ItemStatus {
    data object Idle : ItemStatus
    data object Running : ItemStatus
    data class Success(val elapsedMs: Long) : ItemStatus
    data class Error(val message: String) : ItemStatus
}

data class ConfigServerUiState(
    val running: Boolean = false,
    val port: Int = ConfigWebServer.DEFAULT_PORT,
    val ipAddress: String? = null,
    val error: String? = null
)

enum class HapticCue {
    SUCCESS,
    ERROR
}

class WebhookViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: WebhookRepository = SharedPreferencesWebhookRepository(application)
    private val webhookClient = WebhookClient()
    private val configServer = ConfigWebServer(repository, webhookClient)
    private val wifiHelper = WifiConfigHelper(application)

    val webhooks: StateFlow<List<WebhookItem>> = repository.webhooks
    val groups = repository.groups

    private val _statuses = MutableStateFlow<Map<String, ItemStatus>>(emptyMap())
    val statuses: StateFlow<Map<String, ItemStatus>> = _statuses.asStateFlow()

    private val _serverState = MutableStateFlow(ConfigServerUiState())
    val serverState: StateFlow<ConfigServerUiState> = _serverState.asStateFlow()

    private val _haptics = MutableSharedFlow<HapticCue>(extraBufferCapacity = 4)
    val haptics: SharedFlow<HapticCue> = _haptics.asSharedFlow()

    fun trigger(item: WebhookItem) {
        if (_statuses.value[item.id] is ItemStatus.Running) return

        viewModelScope.launch {
            _statuses.update { it + (item.id to ItemStatus.Running) }
            val result = webhookClient.trigger(item)
            val newStatus = when (result) {
                is WebhookResult.Success -> {
                    _haptics.tryEmit(HapticCue.SUCCESS)
                    ItemStatus.Success(result.elapsedMs)
                }

                is WebhookResult.Failure -> {
                    _haptics.tryEmit(HapticCue.ERROR)
                    ItemStatus.Error(result.message)
                }
            }
            _statuses.update { it + (item.id to newStatus) }

            delay(2_500)
            _statuses.update { current ->
                if (current[item.id] == newStatus) current - item.id else current
            }
        }
    }

    fun startConfigServer() {
        runCatching {
            val port = configServer.start()
            _serverState.value = ConfigServerUiState(
                running = true,
                port = port,
                ipAddress = WifiConfigHelper.findWifiIpv4()
            )
            wifiHelper.requestTemporaryWifi { ip ->
                _serverState.update { it.copy(ipAddress = ip) }
            }
        }.onFailure { e ->
            _serverState.value = ConfigServerUiState(
                running = false,
                error = e.message ?: "Failed to start server"
            )
        }
    }

    fun refreshIp() {
        _serverState.update { it.copy(ipAddress = WifiConfigHelper.findWifiIpv4()) }
    }

    fun stopConfigServer() {
        configServer.stop()
        wifiHelper.releaseTemporaryWifi()
        _serverState.value = ConfigServerUiState(running = false)
    }

    override fun onCleared() {
        super.onCleared()
        stopConfigServer()
    }
}
