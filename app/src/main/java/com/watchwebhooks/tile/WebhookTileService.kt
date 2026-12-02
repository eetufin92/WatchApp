package com.watchwebhooks.tile

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.ChipColors
import androidx.wear.protolayout.material.CompactChip
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.watchwebhooks.MainActivity
import com.watchwebhooks.R
import com.watchwebhooks.data.GroupConfig
import com.watchwebhooks.data.GroupLayout
import com.watchwebhooks.data.SharedPreferencesWebhookRepository
import com.watchwebhooks.data.WebhookColor
import com.watchwebhooks.data.WebhookItem
import com.watchwebhooks.network.WebhookClient
import com.watchwebhooks.network.WebhookResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future

class WebhookTileService : TileService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val webhookClient = WebhookClient()

    override fun onTileRequest(
        requestParams: RequestBuilders.TileRequest
    ): ListenableFuture<TileBuilders.Tile> = serviceScope.future {
        val repo = SharedPreferencesWebhookRepository(applicationContext)
        val allItems = repo.webhooks.value
        val allGroups = repo.groups.value

        val lastId = requestParams.currentState.lastClickableId
        var activeGroup: String? = null
        var status: Pair<String, Int>? = null

        when {
            lastId.startsWith(GROUP_PREFIX) -> {
                activeGroup = lastId.removePrefix(GROUP_PREFIX).takeIf { it.isNotBlank() }
            }

            lastId.startsWith(CLICK_PREFIX) -> {
                val targetId = lastId.removePrefix(CLICK_PREFIX)
                val target = allItems.firstOrNull { it.id == targetId }
                if (target != null) {
                    // Return to root immediately after triggering an item
                    activeGroup = null
                    status = when (val result = webhookClient.trigger(target)) {
                        is WebhookResult.Success -> "✓ ${target.name} (${result.elapsedMs}ms)" to COLOR_OK
                        is WebhookResult.Failure -> "✗ ${result.message}" to COLOR_ERR
                    }
                }
            }
        }

        val rootEntries = buildRootEntries(allItems, allGroups).take(MAX_BUTTONS)
        val rootLayout = buildCircularTileLayout(
            context = applicationContext,
            requestParams = requestParams,
            entries = rootEntries,
            activeGroup = null,
            useSingleRow = false,
            status = status
        )

        val timelineBuilder = TimelineBuilders.Timeline.Builder()
        if (activeGroup != null) {
            val activeGroupConfig = allGroups.firstOrNull { it.name.equals(activeGroup, ignoreCase = true) }
            val folderEntries = allItems.filter { it.group.equals(activeGroup, ignoreCase = true) }
                .take(MAX_BUTTONS)
                .map { TileEntry.Hook(it) }
            val folderLayout = buildCircularTileLayout(
                context = applicationContext,
                requestParams = requestParams,
                entries = folderEntries,
                activeGroup = activeGroup,
                useSingleRow = activeGroupConfig?.layout == GroupLayout.ROW,
                status = null
            )
            val nowMs = System.currentTimeMillis()
            val expireMs = nowMs + FOLDER_TIMEOUT_MS
            timelineBuilder
                .addTimelineEntry(
                    TimelineBuilders.TimelineEntry.Builder()
                        .setValidity(
                            TimelineBuilders.TimeInterval.Builder()
                                .setStartMillis(nowMs)
                                .setEndMillis(expireMs)
                                .build()
                        )
                        .setLayout(
                            LayoutElementBuilders.Layout.Builder()
                                .setRoot(folderLayout)
                                .build()
                        )
                        .build()
                )
                .addTimelineEntry(
                    TimelineBuilders.TimelineEntry.Builder()
                        .setValidity(
                            TimelineBuilders.TimeInterval.Builder()
                                .setStartMillis(expireMs)
                                .build()
                        )
                        .setLayout(
                            LayoutElementBuilders.Layout.Builder()
                                .setRoot(rootLayout)
                                .build()
                        )
                        .build()
                )
        } else {
            timelineBuilder.addTimelineEntry(
                TimelineBuilders.TimelineEntry.Builder()
                    .setLayout(
                        LayoutElementBuilders.Layout.Builder()
                            .setRoot(rootLayout)
                            .build()
                    )
                    .build()
            )
        }

        TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setTileTimeline(timelineBuilder.build())
            .build()
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest
    ): ListenableFuture<ResourceBuilders.Resources> = serviceScope.future {
        ResourceBuilders.Resources.Builder()
            .setVersion(RESOURCES_VERSION)
            .addIdToImageMapping("bolt", drawableRes(R.drawable.ic_bolt))
            .addIdToImageMapping("power", drawableRes(R.drawable.ic_power))
            .addIdToImageMapping("light", drawableRes(R.drawable.ic_light))
            .addIdToImageMapping("tv", drawableRes(R.drawable.ic_tv))
            .addIdToImageMapping("lock", drawableRes(R.drawable.ic_lock))
            .addIdToImageMapping("home", drawableRes(R.drawable.ic_home))
            .addIdToImageMapping("play", drawableRes(R.drawable.ic_play))
            .addIdToImageMapping("moon", drawableRes(R.drawable.ic_moon))
            .addIdToImageMapping("sun", drawableRes(R.drawable.ic_sun))
            .addIdToImageMapping("fan", drawableRes(R.drawable.ic_fan))
            .addIdToImageMapping("thermostat", drawableRes(R.drawable.ic_thermostat))
            .addIdToImageMapping("speaker", drawableRes(R.drawable.ic_speaker))
            .addIdToImageMapping("door", drawableRes(R.drawable.ic_door))
            .addIdToImageMapping("pc", drawableRes(R.drawable.ic_pc))
            .addIdToImageMapping("coffee", drawableRes(R.drawable.ic_coffee))
            .addIdToImageMapping("bell", drawableRes(R.drawable.ic_bell))
            .addIdToImageMapping("up", drawableRes(R.drawable.ic_up))
            .addIdToImageMapping("down", drawableRes(R.drawable.ic_down))
            .addIdToImageMapping("stop", drawableRes(R.drawable.ic_stop))
            .addIdToImageMapping("blinds", drawableRes(R.drawable.ic_blinds))
            .addIdToImageMapping("folder", drawableRes(R.drawable.ic_folder))
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    private fun drawableRes(resId: Int): ResourceBuilders.ImageResource =
        ResourceBuilders.ImageResource.Builder()
            .setAndroidResourceByResId(
                ResourceBuilders.AndroidImageResourceByResId.Builder()
                    .setResourceId(resId)
                    .build()
            )
            .build()

    private sealed interface TileEntry {
        data class Hook(val item: WebhookItem) : TileEntry
        data class Folder(val name: String, val icon: String, val accentColor: WebhookColor) : TileEntry
    }

    companion object {
        private const val MAX_BUTTONS = 7
        private const val FOLDER_TIMEOUT_MS = 5_000L
        private const val RESOURCES_VERSION = "2"
        private const val CLICK_PREFIX = "hook:"
        private const val GROUP_PREFIX = "group:"
        private const val ROOT_ID = "root"

        private const val COLOR_BG = 0xFF000000.toInt()
        private const val COLOR_BTN = 0xFF1A1D21.toInt()
        private const val COLOR_ICON = 0xFFFFFFFF.toInt()
        private const val COLOR_LABEL = 0xFFB0BEC5.toInt()
        private const val COLOR_ACCENT = 0xFF4FC3F7.toInt()
        private const val COLOR_OK = 0xFF81C784.toInt()
        private const val COLOR_ERR = 0xFFFF8A80.toInt()

        private fun buildRootEntries(
            items: List<WebhookItem>,
            groups: List<GroupConfig>
        ): List<TileEntry> {
            val seenGroups = mutableSetOf<String>()
            val result = mutableListOf<TileEntry>()
            for (item in items) {
                val grp = item.group.trim()
                if (grp.isEmpty()) {
                    result.add(TileEntry.Hook(item))
                } else if (seenGroups.add(grp.lowercase())) {
                    val cfg = groups.firstOrNull { it.name.equals(grp, ignoreCase = true) }
                    result.add(
                        TileEntry.Folder(
                            name = cfg?.name ?: grp,
                            icon = cfg?.icon ?: item.icon,
                            accentColor = WebhookColor.fromKey(cfg?.color ?: item.color)
                        )
                    )
                }
            }
            return result
        }

        private fun buildCircularTileLayout(
            context: Context,
            requestParams: RequestBuilders.TileRequest,
            entries: List<TileEntry>,
            activeGroup: String?,
            useSingleRow: Boolean,
            status: Pair<String, Int>?
        ): LayoutElementBuilders.LayoutElement {
            val root = LayoutElementBuilders.Box.Builder()
                .setWidth(DimensionBuilders.expand())
                .setHeight(DimensionBuilders.expand())
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                .setModifiers(
                    ModifiersBuilders.Modifiers.Builder()
                        .setBackground(
                            ModifiersBuilders.Background.Builder()
                                .setColor(ColorBuilders.argb(COLOR_BG))
                                .build()
                        )
                        .build()
                )

            if (entries.isEmpty()) {
                val openAppClickable = ModifiersBuilders.Clickable.Builder()
                    .setId("open_app")
                    .setOnClick(
                        ActionBuilders.LaunchAction.Builder()
                            .setAndroidActivity(
                                ActionBuilders.AndroidActivity.Builder()
                                    .setPackageName(context.packageName)
                                    .setClassName(MainActivity::class.java.name)
                                    .build()
                            )
                            .build()
                    )
                    .build()

                val emptyCol = LayoutElementBuilders.Column.Builder()
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                    .addContent(
                        LayoutElementBuilders.Text.Builder()
                            .setText("No webhooks")
                            .setFontStyle(
                                LayoutElementBuilders.FontStyle.Builder()
                                    .setSize(DimensionBuilders.sp(13f))
                                    .setColor(ColorBuilders.argb(COLOR_LABEL))
                                    .build()
                            )
                            .build()
                    )
                    .addContent(vSpacer(8f))
                    .addContent(
                        CompactChip.Builder(
                            context,
                            "Open App",
                            openAppClickable,
                            requestParams.deviceConfiguration
                        )
                            .setChipColors(ChipColors(COLOR_BTN, COLOR_ICON))
                            .build()
                    )
                root.addContent(emptyCol.build())
                return root.build()
            }

            val rows = if (useSingleRow && entries.size <= 3) {
                listOf(entries)
            } else {
                partitionHoneycomb(entries)
            }
            val cluster = LayoutElementBuilders.Column.Builder()
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)

            if (activeGroup != null) {
                val backClickable = ModifiersBuilders.Clickable.Builder()
                    .setId(ROOT_ID)
                    .setOnClick(ActionBuilders.LoadAction.Builder().build())
                    .build()
                val headerText = status?.first ?: "‹ $activeGroup"
                val headerColor = status?.second ?: COLOR_ACCENT
                cluster.addContent(
                    LayoutElementBuilders.Box.Builder()
                        .setModifiers(
                            ModifiersBuilders.Modifiers.Builder()
                                .setClickable(backClickable)
                                .setPadding(
                                    ModifiersBuilders.Padding.Builder()
                                        .setStart(DimensionBuilders.dp(10f))
                                        .setEnd(DimensionBuilders.dp(10f))
                                        .setTop(DimensionBuilders.dp(2f))
                                        .setBottom(DimensionBuilders.dp(2f))
                                        .build()
                                )
                                .build()
                        )
                        .addContent(
                            LayoutElementBuilders.Text.Builder()
                                .setText(headerText)
                                .setMaxLines(1)
                                .setFontStyle(
                                    LayoutElementBuilders.FontStyle.Builder()
                                        .setSize(DimensionBuilders.sp(11f))
                                        .setColor(ColorBuilders.argb(headerColor))
                                        .build()
                                )
                                .build()
                        )
                        .build()
                )
                cluster.addContent(vSpacer(3f))
            } else if (status != null) {
                cluster.addContent(
                    LayoutElementBuilders.Text.Builder()
                        .setText(status.first)
                        .setMaxLines(1)
                        .setFontStyle(
                            LayoutElementBuilders.FontStyle.Builder()
                                .setSize(DimensionBuilders.sp(11f))
                                .setColor(ColorBuilders.argb(status.second))
                                .build()
                        )
                        .build()
                )
                cluster.addContent(vSpacer(3f))
            }

            rows.forEachIndexed { rowIdx, rowEntries ->
                if (rowIdx > 0) cluster.addContent(vSpacer(5f))
                val row = LayoutElementBuilders.Row.Builder()
                    .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                rowEntries.forEachIndexed { colIdx, entry ->
                    if (colIdx > 0) row.addContent(hSpacer(6f))
                    row.addContent(
                        when (entry) {
                            is TileEntry.Hook -> circularShortcutButton(entry.item)
                            is TileEntry.Folder -> circularFolderButton(entry.name, entry.icon, entry.accentColor)
                        }
                    )
                }
                cluster.addContent(row.build())
            }

            root.addContent(cluster.build())
            return root.build()
        }

        private fun <T> partitionHoneycomb(items: List<T>): List<List<T>> =
            when (items.size) {
                1 -> listOf(items)
                2 -> listOf(items)
                3 -> listOf(items.take(2), items.drop(2))
                4 -> listOf(items.take(2), items.drop(2))
                5 -> listOf(items.take(2), items.drop(2).take(3))
                6 -> listOf(items.take(2), items.drop(2).take(2), items.drop(4))
                else -> listOf(items.take(2), items.drop(2).take(3), items.drop(5).take(2))
            }

        private fun circularFolderButton(
            name: String,
            icon: String,
            palette: WebhookColor
        ): LayoutElementBuilders.LayoutElement {
            val clickable = ModifiersBuilders.Clickable.Builder()
                .setId("$GROUP_PREFIX$name")
                .setOnClick(ActionBuilders.LoadAction.Builder().build())
                .build()
            return circularButton(
                clickable = clickable,
                iconId = resolveIconId(icon),
                label = name.take(9),
                containerArgb = palette.containerArgb,
                accentArgb = palette.accentArgb
            )
        }

        private fun circularShortcutButton(item: WebhookItem): LayoutElementBuilders.LayoutElement {
            val clickable = ModifiersBuilders.Clickable.Builder()
                .setId("$CLICK_PREFIX${item.id}")
                .setOnClick(ActionBuilders.LoadAction.Builder().build())
                .build()

            val palette = WebhookColor.fromKey(item.color)

            return circularButton(
                clickable = clickable,
                iconId = resolveIconId(item.icon),
                label = item.name.take(9),
                containerArgb = palette.containerArgb,
                accentArgb = palette.accentArgb
            )
        }

        private fun resolveIconId(icon: String): String = when (icon.lowercase()) {
            "power", "light", "tv", "lock", "home", "play",
            "moon", "sun", "fan", "thermostat", "speaker", "door", "pc", "coffee", "bell",
            "up", "down", "stop", "blinds", "folder" ->
                icon.lowercase()

            else -> "bolt"
        }

        private fun circularButton(
            clickable: ModifiersBuilders.Clickable,
            iconId: String,
            label: String,
            containerArgb: Int,
            accentArgb: Int
        ): LayoutElementBuilders.LayoutElement {
            val content = LayoutElementBuilders.Column.Builder()
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                .addContent(
                    LayoutElementBuilders.Image.Builder()
                        .setResourceId(iconId)
                        .setWidth(DimensionBuilders.dp(22f))
                        .setHeight(DimensionBuilders.dp(22f))
                        .setColorFilter(
                            LayoutElementBuilders.ColorFilter.Builder()
                                .setTint(ColorBuilders.argb(accentArgb))
                                .build()
                        )
                        .build()
                )
                .addContent(vSpacer(2f))
                .addContent(
                    LayoutElementBuilders.Text.Builder()
                        .setText(label)
                        .setMaxLines(1)
                        .setFontStyle(
                            LayoutElementBuilders.FontStyle.Builder()
                                .setSize(DimensionBuilders.sp(9f))
                                .setColor(ColorBuilders.argb(COLOR_LABEL))
                                .build()
                        )
                        .build()
                )
                .build()

            return LayoutElementBuilders.Box.Builder()
                .setWidth(DimensionBuilders.dp(56f))
                .setHeight(DimensionBuilders.dp(56f))
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                .setModifiers(
                    ModifiersBuilders.Modifiers.Builder()
                        .setClickable(clickable)
                        .setBackground(
                            ModifiersBuilders.Background.Builder()
                                .setColor(ColorBuilders.argb(containerArgb))
                                .setCorner(
                                    ModifiersBuilders.Corner.Builder()
                                        .setRadius(DimensionBuilders.dp(28f))
                                        .build()
                                )
                                .build()
                        )
                        .build()
                )
                .addContent(content)
                .build()
        }

        private fun vSpacer(dp: Float) = LayoutElementBuilders.Spacer.Builder()
            .setHeight(DimensionBuilders.dp(dp))
            .build()

        private fun hSpacer(dp: Float) = LayoutElementBuilders.Spacer.Builder()
            .setWidth(DimensionBuilders.dp(dp))
            .build()
    }
}
