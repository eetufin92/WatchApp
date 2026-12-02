package com.watchwebhooks

import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DoorFront
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import android.net.Uri
import com.watchwebhooks.data.WebhookColor
import com.watchwebhooks.data.WebhookItem
import com.watchwebhooks.ui.HapticCue
import com.watchwebhooks.ui.ItemStatus
import com.watchwebhooks.ui.WebhookViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                WatchWebhooksApp()
            }
        }
    }
}

@Composable
fun WatchWebhooksApp(vm: WebhookViewModel = viewModel()) {
    val navController = rememberSwipeDismissableNavController()
    val view = LocalView.current

    LaunchedEffect(vm) {
        vm.haptics.collect { cue ->
            val feedback = when (cue) {
                HapticCue.SUCCESS -> HapticFeedbackConstants.CONFIRM
                HapticCue.ERROR -> HapticFeedbackConstants.REJECT
            }
            view.performHapticFeedback(feedback)
        }
    }

    SwipeDismissableNavHost(
        navController = navController,
        startDestination = "home"
    ) {
        composable("home") {
            WebhookListScreen(
                vm = vm,
                activeGroup = null,
                onOpenGroup = { groupName ->
                    navController.navigate("group/${Uri.encode(groupName)}")
                },
                onNavigateRoot = {},
                onOpenConfig = { navController.navigate("config") }
            )
        }
        composable(
            route = "group/{groupName}",
            arguments = listOf(navArgument("groupName") { type = NavType.StringType })
        ) { backStackEntry ->
            val groupName = Uri.decode(backStackEntry.arguments?.getString("groupName") ?: "")
            WebhookListScreen(
                vm = vm,
                activeGroup = groupName,
                onOpenGroup = {},
                onNavigateRoot = { navController.popBackStack("home", inclusive = false) },
                onOpenConfig = { navController.navigate("config") }
            )
        }
        composable("config") {
            ConfigServerScreen(
                vm = vm,
                onBack = { navController.popBackStack() }
            )
        }
    }
}

private sealed interface WatchListEntry {
    data class Hook(val item: WebhookItem) : WatchListEntry
    data class Folder(val name: String, val count: Int, val icon: String, val color: WebhookColor) : WatchListEntry
}

@Composable
private fun WebhookListScreen(
    vm: WebhookViewModel,
    activeGroup: String?,
    onOpenGroup: (String) -> Unit,
    onNavigateRoot: () -> Unit,
    onOpenConfig: () -> Unit
) {
    val webhooks by vm.webhooks.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val listState = rememberScalingLazyListState()

    LaunchedEffect(activeGroup, listState.isScrollInProgress) {
        if (activeGroup != null && !listState.isScrollInProgress) {
            kotlinx.coroutines.delay(5_000)
            onNavigateRoot()
        }
    }

    val entries: List<WatchListEntry> = if (activeGroup == null) {
        val grouped = webhooks.filter { it.group.isNotBlank() }.groupBy { it.group.trim() }
        val seenGroups = mutableSetOf<String>()
        buildList {
            for (item in webhooks) {
                val grp = item.group.trim()
                if (grp.isEmpty()) {
                    add(WatchListEntry.Hook(item))
                } else if (seenGroups.add(grp.lowercase())) {
                    val members = grouped.entries
                        .firstOrNull { it.key.equals(grp, ignoreCase = true) }
                        ?.value
                        .orEmpty()
                    val cfg = groups.firstOrNull { it.name.equals(grp, ignoreCase = true) }
                    add(
                        WatchListEntry.Folder(
                            name = cfg?.name ?: grp,
                            count = members.size,
                            icon = cfg?.icon ?: item.icon,
                            color = WebhookColor.fromKey(cfg?.color ?: item.color)
                        )
                    )
                }
            }
        }
    } else {
        webhooks
            .filter { it.group.equals(activeGroup, ignoreCase = true) }
            .map { WatchListEntry.Hook(it) }
    }

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                Text(
                    text = activeGroup ?: "Webhooks",
                    style = MaterialTheme.typography.title3,
                    color = Color(0xFF4FC3F7),
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            if (entries.isEmpty()) {
                item {
                    Text(
                        text = if (activeGroup == null) {
                            "No webhooks yet.\nTap Web Config below."
                        } else {
                            "Folder is empty."
                        },
                        style = MaterialTheme.typography.body2,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            } else {
                items(
                    items = entries,
                    key = { entry ->
                        when (entry) {
                            is WatchListEntry.Hook -> "h:${entry.item.id}"
                            is WatchListEntry.Folder -> "g:${entry.name.lowercase()}"
                        }
                    }
                ) { entry ->
                    when (entry) {
                        is WatchListEntry.Hook -> WebhookChip(
                            item = entry.item,
                            status = statuses[entry.item.id] ?: ItemStatus.Idle,
                            onClick = {
                                vm.trigger(entry.item)
                                if (activeGroup != null) {
                                    onNavigateRoot()
                                }
                            }
                        )

                        is WatchListEntry.Folder -> FolderChip(
                            name = entry.name,
                            count = entry.count,
                            icon = entry.icon,
                            palette = entry.color,
                            onClick = { onOpenGroup(entry.name) }
                        )
                    }
                }
            }

            if (activeGroup == null) {
                item {
                    Chip(
                        onClick = onOpenConfig,
                        label = { Text("Web Config", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        secondaryLabel = { Text("Edit over Wi-Fi") },
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Web Config",
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        colors = ChipDefaults.secondaryChipColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderChip(
    name: String,
    count: Int,
    icon: String,
    palette: WebhookColor,
    onClick: () -> Unit
) {
    Chip(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ChipDefaults.chipColors(backgroundColor = Color(palette.containerArgb)),
        label = {
            Text(
                text = name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        secondaryLabel = {
            Text(
                text = "$count items",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        icon = {
            Icon(
                imageVector = iconForKey(icon),
                contentDescription = name,
                tint = Color(palette.accentArgb),
                modifier = Modifier.size(20.dp)
            )
        }
    )
}

@Composable
private fun WebhookChip(
    item: WebhookItem,
    status: ItemStatus,
    onClick: () -> Unit
) {
    val palette = WebhookColor.fromKey(item.color)
    val containerColor = when (status) {
        is ItemStatus.Success -> Color(0xFF1B5E20)
        is ItemStatus.Error -> Color(0xFF7F1D1D)
        else -> Color(palette.containerArgb)
    }

    val secondary: String? = when (status) {
        ItemStatus.Idle -> null
        ItemStatus.Running -> "Sending..."
        is ItemStatus.Success -> "Done (${status.elapsedMs}ms)"
        is ItemStatus.Error -> status.message
    }

    Chip(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ChipDefaults.chipColors(backgroundColor = containerColor),
        label = {
            Text(
                text = item.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        secondaryLabel = secondary?.let { text ->
            {
                Text(
                    text = text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        icon = {
            when (status) {
                ItemStatus.Running -> CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )

                is ItemStatus.Success -> Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Success",
                    tint = Color(0xFFA5D6A7),
                    modifier = Modifier.size(20.dp)
                )

                is ItemStatus.Error -> Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Error",
                    tint = Color(0xFFFFAB91),
                    modifier = Modifier.size(20.dp)
                )

                ItemStatus.Idle -> Icon(
                    imageVector = iconForKey(item.icon),
                    contentDescription = item.name,
                    tint = Color(palette.accentArgb),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    )
}

@Composable
private fun ConfigServerScreen(
    vm: WebhookViewModel,
    onBack: () -> Unit
) {
    val state by vm.serverState.collectAsStateWithLifecycle()
    val view = LocalView.current

    DisposableEffect(Unit) {
        view.keepScreenOn = true
        vm.startConfigServer()
        onDispose {
            view.keepScreenOn = false
            vm.stopConfigServer()
        }
    }

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Web Config",
                style = MaterialTheme.typography.title3,
                color = Color(0xFF4FC3F7)
            )
            Spacer(Modifier.height(6.dp))

            when {
                state.error != null -> {
                    Text(
                        text = state.error ?: "Error",
                        style = MaterialTheme.typography.body2,
                        color = Color(0xFFFF8A80),
                        textAlign = TextAlign.Center
                    )
                }

                state.ipAddress != null -> {
                    Text(
                        text = "Open in browser:",
                        style = MaterialTheme.typography.caption2,
                        color = Color.LightGray
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "http://${state.ipAddress}:${state.port}",
                        style = MaterialTheme.typography.body1,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF81D4FA),
                        textAlign = TextAlign.Center
                    )
                }

                else -> {
                    Text(
                        text = "Requesting Wi-Fi...\nEnable Wi-Fi on watch if it doesn't connect.",
                        style = MaterialTheme.typography.caption2,
                        color = Color.LightGray,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Chip(
                onClick = { vm.refreshIp() },
                label = { Text("Refresh IP") },
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh IP",
                        modifier = Modifier.size(18.dp)
                    )
                },
                colors = ChipDefaults.secondaryChipColors()
            )
            Spacer(Modifier.height(4.dp))
            Chip(
                onClick = onBack,
                label = { Text("Done") },
                colors = ChipDefaults.primaryChipColors()
            )
        }
    }
}

private fun iconForKey(key: String): ImageVector = when (key.lowercase()) {
    "power" -> Icons.Rounded.PowerSettingsNew
    "light" -> Icons.Rounded.Lightbulb
    "tv" -> Icons.Rounded.Tv
    "lock" -> Icons.Rounded.Lock
    "home" -> Icons.Rounded.Home
    "play" -> Icons.Rounded.PlayArrow
    "moon" -> Icons.Rounded.NightlightRound
    "sun" -> Icons.Rounded.WbSunny
    "fan" -> Icons.Rounded.AcUnit
    "thermostat" -> Icons.Rounded.Thermostat
    "speaker" -> Icons.Rounded.Speaker
    "door" -> Icons.Rounded.DoorFront
    "pc" -> Icons.Rounded.Computer
    "coffee" -> Icons.Rounded.LocalCafe
    "bell" -> Icons.Rounded.Notifications
    "up" -> Icons.Rounded.ArrowUpward
    "down" -> Icons.Rounded.ArrowDownward
    "stop" -> Icons.Rounded.Stop
    "blinds" -> Icons.Rounded.Window
    else -> Icons.Rounded.Bolt
}
