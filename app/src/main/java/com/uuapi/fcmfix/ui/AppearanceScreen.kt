package com.uuapi.fcmfix.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.*
import com.uuapi.apkuikit.motion.SpotlightCard
import com.uuapi.apkuikit.theme.ColorMode
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.ui.theme.AppearanceSettings
import com.uuapi.fcmfix.ui.theme.appearanceSegment
import com.uuapi.fcmfix.ui.theme.colorModeFor
import com.uuapi.fcmfix.ui.theme.withoutMonet
import com.uuapi.fcmfix.util.L10n
import com.uuapi.fcmfix.util.SelfCheck.Level
import kotlinx.coroutines.delay

/**
 * Appearance page: a live preview card, a four-way theme switch, wallpaper colour, the accent
 * colour picker, the frosted bottom bar and reset. Everything else is fixed to the default look.
 */
@Composable
fun AppearanceScreen(
    state: AppUiState,
    actions: AppActions,
    onBack: () -> Unit,
) {
    val appearance = state.appearance
    // While the picker is being dragged only the local draft changes; the seed is saved once the
    // finger rests, so a drag does not write SharedPreferences on every pointer event.
    var draftColor by remember(appearance.keyColor) { mutableStateOf(Color(appearance.keyColor)) }
    LaunchedEffect(draftColor) {
        val argb = draftColor.toArgb()
        if (argb == appearance.keyColor) return@LaunchedEffect
        delay(180)
        actions.setKeyColor(argb)
    }
    TabScaffold(
        title = L10n.t("外观与配色"),
        subtitle = L10n.t("主题、主色与底栏"),
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = L10n.t("返回"))
            }
        },
    ) { padding ->
        PageColumn(Modifier.padding(padding).fillMaxSize()) {
            item { AppearancePreview() }
            item { SectionHeader(L10n.t("主题")) }
            item {
                GroupCard {
                    GroupBlock(Modifier.padding(16.dp)) {
                        SegmentedTabs(
                            options = listOf(
                                L10n.t("跟随系统"),
                                L10n.t("浅色"),
                                L10n.t("深色"),
                                L10n.t("纯黑"),
                            ),
                            selectedIndex = appearanceSegment(appearance.colorMode),
                            onSelect = { actions.setColorMode(colorModeFor(it, appearance.colorMode.monet)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    RowDivider()
                    SettingsSwitchRow(
                        icon = R.drawable.ic_brightness,
                        title = L10n.t("壁纸取色"),
                        summary = L10n.t("按系统壁纸生成配色"),
                        checked = appearance.colorMode.monet,
                        onChange = { checked ->
                            val next = if (checked) {
                                when (appearanceSegment(appearance.colorMode)) {
                                    0 -> ColorMode.MONET_SYSTEM
                                    1 -> ColorMode.MONET_LIGHT
                                    else -> ColorMode.MONET_DARK
                                }
                            } else {
                                withoutMonet(appearance.colorMode)
                            }
                            actions.setColorMode(next)
                        },
                    )
                }
            }
            item { SectionHeader(L10n.t("主色")) }
            item {
                GroupCard {
                    GroupBlock(Modifier.fillMaxWidth().padding(16.dp)) {
                        StyleColorPicker(
                            color = draftColor,
                            onColorChange = { picked ->
                                draftColor = picked
                                if (appearance.colorMode.monet) {
                                    actions.setColorMode(withoutMonet(appearance.colorMode))
                                }
                            },
                        )
                    }
                }
            }
            item { SectionHeader(L10n.t("底栏")) }
            item {
                GroupCard {
                    SettingsSwitchRow(
                        icon = R.drawable.ic_dashboard,
                        title = L10n.t("磨砂底栏"),
                        summary = L10n.t("开启后半透明磨砂玻璃，关闭为实底胶囊"),
                        checked = appearance.glassBar,
                        onChange = actions::setGlassBar,
                    )
                }
            }
            item { SectionHeader(L10n.t("重置")) }
            item {
                GroupCard {
                    SettingsActionRow(
                        icon = R.drawable.ic_refresh,
                        title = L10n.t("恢复默认外观"),
                        summary = L10n.t("主题、主色与底栏恢复初始值"),
                        trailingIcon = R.drawable.ic_chevron_right,
                        onClick = actions::resetAppearance,
                    )
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

/** A non-interactive preview of the active theme, seed colour and pill style. */
@Composable
private fun AppearancePreview() {
    val scheme = MaterialTheme.colorScheme
    SpotlightCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        containerColor = scheme.surfaceContainerHigh,
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ApkUiAvatar(name = "FCMFix", size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "FCMFix",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        L10n.t("外观预览"),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                StatusTag(L10n.t("正常"), Level.OK)
            }
            Spacer(Modifier.height(14.dp))
            ApkUiLinearProgress(
                progress = 0.72f,
                modifier = Modifier.fillMaxWidth(),
                color = scheme.primary,
                containerColor = scheme.surfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(L10n.t("主色"), scheme.primaryContainer, scheme.onPrimaryContainer)
                Pill(L10n.t("底栏"), scheme.secondaryContainer, scheme.onSecondaryContainer)
                Pill(L10n.t("通知"), scheme.tertiaryContainer, scheme.onTertiaryContainer)
            }
        }
    }
}

