package com.uuapi.fcmfix.ui

import com.uuapi.uikit.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.uuapi.fcmfix.R
import com.uuapi.uikit.theme.ColorMode
import com.uuapi.uikit.theme.ColorSpecOption
import com.uuapi.uikit.theme.ContrastOption
import com.uuapi.fcmfix.ui.theme.HomeLayout
import com.uuapi.uikit.theme.KeyColor
import com.uuapi.uikit.theme.KeyColors
import com.uuapi.uikit.theme.PaletteStyleOption
import com.uuapi.uikit.theme.UiStyle

/**
 * Appearance page following FinaSU's settings language: each axis is one dropdown row (title,
 * current value in primary, explanatory summary) instead of a wall of chips, exactly like
 * FinaSU's `SegmentedDropdownItem`. Palette tokens (TonalSpot, Neutral, …) and home layout names
 * (CircleUI, GridUI, FocusUI, DashboardUI, StatsUI) stay in English.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(
    state: AppUiState,
    actions: AppActions,
    onBack: () -> Unit,
) {
    val appearance = state.appearance
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            TopAppBar(
                title = { Text("外观与配色") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        },
    ) { padding ->
        PageColumn(Modifier.padding(padding).fillMaxSize()) {
            item { SectionHeader("皮肤与首页") }
            item {
                GroupCard {
                    DropdownRow(
                        title = "皮肤",
                        value = appearance.uiStyle.label,
                        summary = appearance.uiStyle.description,
                        icon = R.drawable.ic_palette,
                        options = UiStyle.entries.map { it.label },
                        selectedIndex = appearance.uiStyle.ordinal,
                        onSelect = { actions.setUiStyle(UiStyle.entries[it]) },
                    )
                    RowDivider()
                    DropdownRow(
                        title = "首页布局",
                        value = appearance.homeLayout.label,
                        summary = appearance.homeLayout.description,
                        leading = {
                            LayoutPreview(
                                layout = appearance.homeLayout,
                                selected = true,
                                modifier = Modifier.size(44.dp),
                            )
                        },
                        leadingSize = 44.dp,
                        options = HomeLayout.entries.map { it.label },
                        selectedIndex = appearance.homeLayout.ordinal,
                        onSelect = { actions.setHomeLayout(HomeLayout.entries[it]) },
                    )
                }
            }

            item { SectionHeader("首页内容（所有布局共用）") }
            item {
                val display = appearance.homeDisplay
                GroupCard {
                    AppearanceSwitchRow(
                        R.drawable.ic_dashboard, "指标与连接概览",
                        "显示首页的计数瓦片、连接与系统框架概览；关闭后保留结论卡与检查详情",
                        display.showMetrics,
                    ) { actions.setHomeDisplay(display.copy(showMetrics = it)) }
                    RowDivider()
                    AppearanceSwitchRow(
                        R.drawable.ic_guide, "分组检查详情",
                        "显示模块 / Hook / 配置同步等分组检查项；关闭后首页更简洁",
                        display.showChecks,
                    ) { actions.setHomeDisplay(display.copy(showChecks = it)) }
                    RowDivider()
                    AppearanceSwitchRow(
                        R.drawable.ic_refresh, "检测时间说明",
                        "显示上次检测时间与每 60 秒自动检测的说明",
                        display.showStamp,
                    ) { actions.setHomeDisplay(display.copy(showStamp = it)) }
                    RowDivider()
                    AppearanceSwitchRow(
                        R.drawable.ic_report, "反馈与日志入口",
                        "显示复制结果、导出完整报告与查看模块日志入口",
                        display.showFeedback,
                    ) { actions.setHomeDisplay(display.copy(showFeedback = it)) }
                }
            }
            item { NoteText("结论卡始终保留；以上开关对 CircleUI / GridUI / FocusUI / DashboardUI / StatsUI 同时生效。") }

            item { SectionHeader("配色方案") }
            item {
                GroupCard {
                    DropdownRow(
                        title = "配色模式",
                        value = appearance.colorMode.label,
                        summary = colorModeSummary(appearance.colorMode),
                        icon = R.drawable.ic_brightness,
                        options = ColorMode.entries.map { it.label },
                        selectedIndex = appearance.colorMode.ordinal,
                        onSelect = { actions.setColorMode(ColorMode.entries[it]) },
                    )
                    RowDivider()
                    ListRow(
                        leading = { StyleRowIcon(R.drawable.ic_palette) },
                        headline = { RowTitle("主色") },
                        supporting = {
                            RowSummary(
                                if (appearance.colorMode.monet) {
                                    "当前为壁纸取色模式，主色仅在非壁纸模式（跟随系统 / 浅色 / 深色 / AMOLED 纯黑）下生效"
                                } else {
                                    "当前主色：${KeyColors.all.firstOrNull { it.argb == appearance.keyColor }?.label ?: "自定义"}"
                                }
                            )
                        },
                    )
                    Column(
                        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            KeyColors.all.forEach { option ->
                                KeyColorSwatch(
                                    option = option,
                                    selected = appearance.keyColor == option.argb,
                                    onClick = { actions.setKeyColor(option.argb) },
                                )
                            }
                        }
                    }
                    RowDivider()
                    DropdownRow(
                        title = "调色板样式",
                        value = appearance.paletteStyle.label,
                        summary = appearance.paletteStyle.description,
                        leading = { StyleRowIcon(R.drawable.ic_palette) },
                        options = PaletteStyleOption.entries.map { it.label },
                        selectedIndex = appearance.paletteStyle.ordinal,
                        onSelect = { actions.setPaletteStyle(PaletteStyleOption.entries[it]) },
                    )
                    RowDivider()
                    DropdownRow(
                        title = "颜色规格",
                        value = appearance.colorSpec.label,
                        summary = colorSpecSummary(appearance.colorSpec, appearance.paletteStyle),
                        options = ColorSpecOption.entries.map { it.label },
                        selectedIndex = appearance.colorSpec.ordinal,
                        onSelect = { actions.setColorSpec(ColorSpecOption.entries[it]) },
                    )
                    RowDivider()
                    DropdownRow(
                        title = "对比度",
                        value = appearance.contrast.label,
                        summary = "对比度越高，文字与控件的明暗差越大，适合强光或视力不佳时使用",
                        options = ContrastOption.entries.map { it.label },
                        selectedIndex = appearance.contrast.ordinal,
                        onSelect = { actions.setContrast(ContrastOption.entries[it]) },
                    )
                }
            }

            item { SectionHeader("悬浮底栏（页面上滑自动隐藏）") }
            item {
                GroupCard {
                    ListRow(
                        leading = { StyleRowIcon(R.drawable.ic_palette) },
                        headline = { RowTitle("磨砂玻璃底栏") },
                        supporting = {
                            RowSummary(
                                if (appearance.glassBar) {
                                    "已切换为磨砂玻璃：实时模糊与玻璃膜（Android 13+），低版本使用半透明磨砂膜"
                                } else {
                                    "默认是与 FinaSU 一致的干净实底胶囊：无遮罩、无阴影；打开后切换为磨砂玻璃"
                                }
                            )
                        },
                        trailing = {
                            StyleSwitch(
                                checked = appearance.glassBar,
                                onCheckedChange = actions::setGlassBar,
                            )
                        },
                        onClick = { actions.setGlassBar(!appearance.glassBar) },
                    )
                }
            }
            item {
                NoteText("底栏是干净的悬浮胶囊，页面上滑时自动隐藏，向下滑、回到顶部或切换页签时重新出现。")
            }

            item { SectionHeader("其他") }
            item {
                GroupCard {
                    ListRow(
                        leading = { StyleRowIcon(R.drawable.ic_refresh) },
                        headline = { RowTitle("恢复默认外观") },
                        supporting = { RowSummary("皮肤、首页布局、配色与底栏全部回到初始值") },
                        onClick = actions::resetAppearance,
                    )
                }
            }
            item { Spacer(Modifier.size(8.dp)) }
        }
    }
}

/**
 * FinaSU's `SegmentedDropdownItem` in our skin-aware row: title + summary on the left, the current
 * value in primary on the trailing side, tap opens a menu with the options and a check mark.
 */
@Composable
private fun DropdownRow(
    title: String,
    value: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: Int? = null,
    leading: (@Composable () -> Unit)? = null,
    leadingSize: Dp = 24.dp,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        ListRow(
            leading = leading ?: icon?.let { { StyleRowIcon(it) } },
            leadingSize = leadingSize,
            headline = { RowTitle(title) },
            supporting = summary?.let { { RowSummary(it) } },
            trailing = {
                // The menu is anchored to the trailing value, so it opens on the right where the
                // user is looking/tapping instead of jumping to the row's left edge.
                Box {
                    Text(
                        text = value,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 150.dp),
                    )
                    DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false },
                        shape = RoundedCornerShape(16.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        options.forEachIndexed { index, label ->
                            val selected = index == selectedIndex
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = label,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                },
                                onClick = {
                                    expanded = false
                                    if (!selected) onSelect(index)
                                },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            painterResource(R.drawable.ic_check),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                } else {
                                    null
                                },
                                modifier = Modifier.widthIn(min = 180.dp),
                            )
                        }
                    }
                }
            },
            onClick = { expanded = true },
        )
    }
}

@Composable
private fun AppearanceSwitchRow(
    icon: Int,
    title: String,
    summary: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    ListRow(
        leading = { StyleRowIcon(icon) },
        headline = { RowTitle(title) },
        supporting = { RowSummary(summary) },
        trailing = { StyleSwitch(checked = checked, onCheckedChange = onChange) },
        onClick = { onChange(!checked) },
    )
}

private fun colorModeSummary(mode: ColorMode): String = when (mode) {
    ColorMode.SYSTEM -> "跟随系统深浅色，用主色种子生成配色"
    ColorMode.LIGHT -> "始终浅色，用主色种子生成配色"
    ColorMode.DARK -> "始终深色，用主色种子生成配色"
    ColorMode.MONET_SYSTEM -> "从系统壁纸取色并跟随系统深浅色"
    ColorMode.MONET_LIGHT -> "从系统壁纸取色，始终浅色"
    ColorMode.MONET_DARK -> "从系统壁纸取色，始终深色"
    ColorMode.DARK_AMOLED -> "始终深色，中性表面压到纯黑（适合 OLED）"
}

private fun colorSpecSummary(spec: ColorSpecOption, style: PaletteStyleOption): String =
    if (spec == ColorSpecOption.SPEC_2025 && !style.supportsSpec2025) {
        "M3e 2025 仅支持 TonalSpot / Neutral / Vibrant / Expressive；当前样式会自动回退到 MD3 2021"
    } else {
        spec.description
    }

/** A seed colour swatch with a selection ring. */
@Composable
private fun KeyColorSwatch(option: KeyColor, selected: Boolean, onClick: () -> Unit) {
    val ring = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent
    Box(
        Modifier
            .size(44.dp)
            .border(2.dp, ring, CircleShape)
            .padding(4.dp)
            .clip(CircleShape)
            .background(option.color)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.9f)),
            )
        }
    }
}

/** Schematic miniature of a home layout (FinaSU's layout previews), drawn with rounded blocks. */
@Composable
private fun LayoutPreview(layout: HomeLayout, selected: Boolean, modifier: Modifier = Modifier) {
    val accent = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val dim = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.24f)
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val gap = w * 0.08f
        val corner = CornerRadius(w * 0.12f, w * 0.12f)
        fun rr(x: Float, y: Float, rw: Float, rh: Float, color: Color) {
            drawRoundRect(color, Offset(x, y), Size(rw, rh), corner)
        }
        when (layout) {
            HomeLayout.CIRCLE -> {
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(w * 0.25f, h * 0.02f),
                    size = Size(w * 0.5f, w * 0.5f),
                    style = Stroke(w * 0.09f),
                )
                rr(0f, h * 0.72f, (w - gap) / 2, h * 0.26f, dim)
                rr((w + gap) / 2, h * 0.72f, (w - gap) / 2, h * 0.26f, dim)
            }
            HomeLayout.GRID -> {
                rr(0f, 0f, (w - gap) / 2, h, accent.copy(alpha = 0.85f))
                rr((w + gap) / 2, 0f, (w - gap) / 2, (h - gap) / 2, dim)
                rr((w + gap) / 2, (h + gap) / 2, (w - gap) / 2, (h - gap) / 2, dim)
            }
            HomeLayout.FOCUS -> {
                val s = (w - gap) / 2
                rr(0f, 0f, s, s, accent.copy(alpha = 0.85f))
                rr(s + gap, 0f, s, s, dim)
                rr(0f, s + gap, s, s, dim)
                rr(s + gap, s + gap, s, s, dim)
            }
            HomeLayout.DASHBOARD -> {
                rr(0f, 0f, w, h * 0.34f, accent.copy(alpha = 0.85f))
                val s = (w - gap) / 2
                rr(0f, h * 0.42f, s, h * 0.27f, dim)
                rr(s + gap, h * 0.42f, s, h * 0.27f, dim)
                rr(0f, h * 0.73f, s, h * 0.27f, dim)
                rr(s + gap, h * 0.73f, s, h * 0.27f, dim)
            }
            HomeLayout.STATS -> {
                rr(0f, 0f, w * 0.42f, h * 0.28f, accent)
                rr(w * 0.52f, 0f, w * 0.48f, h * 0.28f, accent.copy(alpha = 0.7f))
                val fractions = listOf(0.78f, 0.58f, 0.38f)
                fractions.forEachIndexed { index, fraction ->
                    val y = h * (0.42f + index * 0.2f)
                    rr(0f, y, w, h * 0.1f, dim)
                    rr(0f, y, w * fraction, h * 0.1f, accent)
                }
            }
        }
    }
}
