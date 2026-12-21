package com.uuapi.fcmfix.ui

import com.uuapi.apkuikit.TopBarTitle

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.ui.model.Row
import com.uuapi.fcmfix.ui.model.RowKind
import com.uuapi.fcmfix.ui.theme.HomeLayout
import com.uuapi.fcmfix.util.L10n

/** A page's rows as cards: each section's checks share one card; notes stand alone. */
sealed interface Block {
    data class Header(val title: String) : Block
    data class Checks(val rows: List<Row>) : Block
    data class Note(val text: String) : Block
}

fun blocks(rows: List<Row>): List<Block> {
    val blocks = ArrayList<Block>()
    var checks = ArrayList<Row>()
    fun flush() {
        if (checks.isNotEmpty()) blocks += Block.Checks(checks)
        checks = ArrayList()
    }
    for (row in rows) {
        when (row.kind) {
            RowKind.SECTION -> {
                flush()
                blocks += Block.Header(row.title)
            }
            RowKind.NOTE -> {
                flush()
                blocks += Block.Note(row.detail)
            }
            RowKind.CHECK, RowKind.EVENT -> checks += row
        }
    }
    flush()
    return blocks
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusTab(
    state: AppUiState,
    actions: AppActions,
    nav: Navigation,
    modifier: Modifier = Modifier,
    onOpenTab: (Tab) -> Unit = {},
) {
    val subtitle = when {
        state.report == null || state.connection == com.uuapi.fcmfix.ui.data.ModuleConnection.State.Connecting ->
            L10n.t("正在连接系统框架并检测…")
        state.refreshing -> L10n.t("正在重新检测…")
        else -> L10n.f("上次检测 %s · 每 60 秒自动更新", freshnessText(state.lastRefresh))
    }
    TabScaffold(
        title = { TopBarTitle("FCMFix", subtitle) },
        modifier = modifier,
        actions = {
            RecheckButton(refreshing = state.refreshing, onClick = actions::recheckStatus)
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing && !state.loading,
            onRefresh = actions::refreshStatus,
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            when (state.appearance.homeLayout) {
                HomeLayout.CIRCLE -> CircleHomeContent(state, actions, nav, onOpenTab)
                HomeLayout.GRID -> GridHomeContent(state, actions, nav, onOpenTab)
                HomeLayout.FOCUS -> FocusHomeContent(state, actions, nav, onOpenTab)
                HomeLayout.DASHBOARD -> DashboardHomeContent(state, actions, nav, onOpenTab)
                HomeLayout.STATS -> StatsHomeContent(state, actions, nav, onOpenTab)
            }
        }
    }
}
