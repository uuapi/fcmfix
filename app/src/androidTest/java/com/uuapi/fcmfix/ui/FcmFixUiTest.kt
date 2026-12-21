package com.uuapi.fcmfix.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.theme.ColorMode
import com.uuapi.fcmfix.ui.data.InstalledApp
import com.uuapi.fcmfix.ui.data.ModuleConnection
import com.uuapi.fcmfix.ui.data.StyleStore
import com.uuapi.fcmfix.ui.model.Page
import com.uuapi.fcmfix.ui.model.Row
import com.uuapi.fcmfix.ui.model.RowKind
import com.uuapi.fcmfix.ui.model.SummaryTile
import com.uuapi.fcmfix.ui.theme.AppearanceSettings
import com.uuapi.fcmfix.ui.theme.FcmFixTheme
import com.uuapi.fcmfix.util.SelfCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FcmFixUiTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private class RecordingActions : AppActions by AppActions.None {
        var mode: ColorMode? = null
        var scanned = false
        var hideIconValue: Boolean? = null
        var exported = false
        override fun setColorMode(mode: ColorMode) { this.mode = mode }
        override fun scanApps() { scanned = true }
        override fun setHideIcon(enabled: Boolean) { hideIconValue = enabled }
        override fun exportConfig() { exported = true }
    }

    private val blankState = AppUiState(
        connection = ModuleConnection.State.Missing,
        config = null,
        apps = null,
        report = null,
    )

    private fun themed(content: @Composable () -> Unit) {
        composeTestRule.setContent {
            FcmFixTheme(appearance = AppearanceSettings(), darkTheme = false, content = content)
        }
    }

    private fun navigation(actions: AppActions): Navigation {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return Navigation(context, actions, openApp = {}, copy = {})
    }

    @Test
    fun couiBottomSheetHostsContent() {
        themed {
            StyleBottomSheet(title = "底部面板", onDismissRequest = {}) {
                Text("面板内容")
            }
        }
        composeTestRule.onNodeWithText("底部面板").assertExists()
        composeTestRule.onNodeWithText("面板内容").assertExists()
    }

    @Test
    fun guideFlagIsNotAffectedByStartupPrefsAndRespectsDismiss() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        // TileStore writes at startup; that must not look like an upgraded install.
        prefs.edit().putInt("tileState", 0).putString("tileLabel", "未接通").commit()
        assertTrue(StyleStore.shouldShowGuide(context))
        StyleStore.markGuideSeen(context)
        assertFalse(StyleStore.shouldShowGuide(context))
        prefs.edit().clear().commit()
    }

    @Test
    fun metricTileShowsContentAndHandlesClick() {
        var clicked = false
        themed {
            MetricTile(
                tile = SummaryTile("FCM 连接", "已连接", "Wi-Fi", SelfCheck.Level.OK, null),
                onClick = { clicked = true },
            )
        }
        composeTestRule.onNodeWithText("FCM 连接").assertExists()
        // MorphDigits exposes its rolling value through contentDescription.
        composeTestRule.onNodeWithContentDescription("已连接").assertExists()
        composeTestRule.onNodeWithText("Wi-Fi").assertExists()
        composeTestRule.onNodeWithText("FCM 连接").performClick()
        assertTrue(clicked)
    }

    @Test
    fun checkRowItemShowsDetailAndHint() {
        themed {
            CheckRowItem(
                Row(
                    kind = RowKind.CHECK,
                    page = Page.OVERVIEW,
                    level = SelfCheck.Level.WARN,
                    title = "系统框架 Hook",
                    detail = "3 项生效",
                    hint = "1 项失配",
                ),
            )
        }
        composeTestRule.onNodeWithText("系统框架 Hook").assertExists()
        composeTestRule.onNodeWithText("3 项生效").assertExists()
        composeTestRule.onNodeWithText("1 项失配").assertExists()
    }

    @Test
    fun appearanceScreenShowsCoreControlsAndReturnsOnBack() {
        val actions = RecordingActions()
        var backed = false
        themed { AppearanceScreen(blankState, actions, onBack = { backed = true }) }
        for (text in listOf(
            "外观与配色", "主题", "跟随系统", "浅色", "深色", "纯黑", "壁纸取色",
        )) {
            composeTestRule.onNodeWithText(text).assertExists()
        }
        // The bottom rows live further down the lazy page.
        composeTestRule.onNode(hasScrollAction()).performScrollToNode(hasText("磨砂底栏"))
        composeTestRule.onNodeWithText("磨砂底栏").assertExists()
        composeTestRule.onNode(hasScrollAction()).performScrollToNode(hasText("恢复默认外观"))
        composeTestRule.onNodeWithText("恢复默认外观").assertExists()
        composeTestRule.onNodeWithContentDescription("返回").performClick()
        assertTrue(backed)
    }

    @Test
    fun appearanceScreenThemeSegmentCallsSetColorMode() {
        val actions = RecordingActions()
        themed { AppearanceScreen(blankState, actions, onBack = {}) }
        composeTestRule.onNodeWithText("深色").performClick()
        // Default appearance follows wallpaper colours, so dark stays in the MONET variant.
        assertEquals(ColorMode.MONET_DARK, actions.mode)
    }

    @Test
    fun settingsScreenShowsStatusSectionsAndOpensAppearance() {
        val actions = RecordingActions()
        val nav = navigation(actions)
        var opened = false
        themed { SettingsScreen(blankState, actions, nav, onOpenAppearance = { opened = true }) }
        for (text in listOf(
            "设置", "FCMFix", "未激活", "未连接 LSPosed，配置暂不可修改",
        )) {
            composeTestRule.onNodeWithText(text).assertExists()
        }
        val list = composeTestRule.onNode(hasScrollAction())
        for (text in listOf("外观", "放行", "推送", "系统兼容", "网络", "备份", "关于")) {
            list.performScrollToNode(hasText(text))
            composeTestRule.onNodeWithText(text).assertExists()
        }
        list.performScrollToNode(hasText("外观与配色"))
        composeTestRule.onNodeWithText("外观与配色").performClick()
        assertTrue(opened)
    }

    @Test
    fun settingsScreenToggleAndActionRowsCallBackActions() {
        val actions = RecordingActions()
        val nav = navigation(actions)
        themed { SettingsScreen(blankState.copy(hideIcon = true), actions, nav) }
        composeTestRule.onNodeWithText("隐藏桌面图标").performClick()
        assertEquals(false, actions.hideIconValue)
        val list = composeTestRule.onNode(hasScrollAction())
        list.performScrollToNode(hasText("导出配置"))
        composeTestRule.onNodeWithText("导出配置").performClick()
        assertTrue(actions.exported)
    }

    @Test
    fun settingsAboutOpensTemplateAndReturnsToHub() {
        val actions = RecordingActions()
        val nav = navigation(actions)
        themed { SettingsScreen(blankState.copy(versionName = "1.0.0"), actions, nav) }
        val list = composeTestRule.onNode(hasScrollAction())
        list.performScrollToNode(hasText("关于 FCMFix"))
        composeTestRule.onNodeWithText("关于 FCMFix").performClick()
        for (text in listOf("FCMFix", "1.0.0", "系统版本", "上游项目", "本分支")) {
            composeTestRule.onNodeWithText(text).assertExists()
        }
        composeTestRule.onNodeWithContentDescription("返回设置").performClick()
        composeTestRule.onNodeWithText("设置").assertExists()
    }

    @Test
    fun appDetailContentShowsAllowRowAndSettingsAction() {
        val item = AppItem(InstalledApp("com.demo.alpha", "演示应用", true), allowed = false, auto = false, check = null)
        themed {
            AppDetailContent(
                item = item,
                editable = true,
                onToggle = {},
                onEnableNotify = {},
                onOpenSettings = {},
                onExport = {},
                exportable = false,
            )
        }
        composeTestRule.onNodeWithText("演示应用").assertExists()
        composeTestRule.onNodeWithText("com.demo.alpha").assertExists()
        composeTestRule.onNodeWithText("包含 FCM").assertExists()
        composeTestRule.onNodeWithText("放行").assertExists()
        composeTestRule.onNodeWithText("应用设置").assertExists()
    }

    @Test
    fun appDetailShowsSkeletonWhileOnDemandCheckIsPending() {
        val item = AppItem(InstalledApp("com.demo.beta", "演示应用", true), allowed = true, auto = false, check = null, pending = true)
        themed {
            AppDetailContent(
                item = item,
                editable = true,
                onToggle = {},
                onEnableNotify = {},
                onOpenSettings = {},
                onExport = {},
                exportable = false,
            )
        }
        composeTestRule.onNodeWithText("开机以来").assertExists()
    }

    @Test
    fun appsTabShowsSearchFiltersRowAndRescans() {
        val actions = RecordingActions()
        val state = blankState.copy(apps = listOf(InstalledApp("com.demo.alpha", "Alpha", true)))
        val nav = navigation(actions)
        composeTestRule.setContent {
            FcmFixTheme(appearance = AppearanceSettings(), darkTheme = false) {
                AppsTab(state, actions, nav)
            }
        }
        composeTestRule.onNodeWithText("已放行 0 / 共 1 个").assertExists()
        composeTestRule.onNodeWithText("搜索应用名称或包名").assertExists()
        for (text in listOf("全部", "包含 FCM", "已放行", "需要注意")) {
            composeTestRule.onNodeWithText(text).assertExists()
        }
        composeTestRule.onNodeWithText("Alpha").assertExists()
        composeTestRule.onNodeWithText("com.demo.alpha").assertExists()
        composeTestRule.onNodeWithContentDescription("重新扫描应用").performClick()
        assertTrue(actions.scanned)
    }
}
