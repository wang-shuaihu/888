package com.workbuddy.sectorradar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.BottomNavigation
import androidx.compose.material.BottomNavigationItem
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.IconButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

@Composable
fun RadarApp(viewModel: RadarViewModel) {
    var tab by remember { mutableStateOf("all") }
    var sub by remember { mutableStateOf("all") }
    var sort by remember { mutableStateOf("score") }
    var nav by remember { mutableStateOf("rank") }
    var detailKey by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showAlerts by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var clock by remember { mutableStateOf(bjClock()) }

    DisposableEffect(Unit) {
        onDispose { viewModel.close() }
    }
    LaunchedEffect(Unit) {
        while (isActive) {
            clock = bjClock()
            delay(30_000)
        }
    }
    LaunchedEffect(viewModel.settings.interval) {
        viewModel.refresh()
        while (isActive) {
            val seconds = if (anyMarketOpen()) viewModel.settings.interval else maxOf(viewModel.settings.interval, 300)
            delay(seconds * 1000L)
            viewModel.refresh()
        }
    }

    RadarTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = Bg) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Header(
                        clock = clock,
                        loading = viewModel.loading,
                        error = viewModel.error.isNotEmpty(),
                        lastUpdate = viewModel.lastUpdate,
                        onRefresh = { viewModel.refresh() },
                        onSettings = { showSettings = true }
                    )
                    MarketTabs(tab) {
                        tab = it
                        sub = "all"
                        nav = "rank"
                    }
                    val visible = viewModel.visibleSectors(tab, sub, sort, nav, false)
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        item { MarketStateCard(viewModel.marketStates) }
                        item {
                            FilterRow(
                                tab = tab,
                                sub = sub,
                                sort = sort,
                                onSub = { sub = it },
                                onSort = {
                                    val order = listOf("score", "pct", "vol", "breadth")
                                    sort = order[(order.indexOf(sort) + 1) % order.size]
                                }
                            )
                        }
                        if (viewModel.error.isNotEmpty()) {
                            item {
                                Text(
                                    viewModel.error,
                                    color = Gold,
                                    fontSize = 12.sp,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                                )
                            }
                        }
                        if (visible.isEmpty() && !viewModel.loading) {
                            item {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 50.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        if (viewModel.error.isNotEmpty() && viewModel.sectors.isEmpty()) "行情暂时不可用"
                                        else if (nav == "star") "还没有自选板块，点击卡片右下角 ☆ 收藏"
                                        else "暂无符合条件的板块",
                                        color = TextMuted,
                                        fontSize = 13.sp
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    SmallButton("重新加载") { viewModel.refresh() }
                                }
                            }
                        }
                        itemsIndexed(visible, key = { _, item -> item.key }) { index, sector ->
                            SectorCard(
                                sector = sector,
                                rank = index + 1,
                                starred = viewModel.stars[sector.key] == true,
                                onClick = { detailKey = sector.key },
                                onStar = { viewModel.toggleStar(sector) }
                            )
                        }
                        item {
                            Text(
                                "数据口径与免责声明",
                                color = Accent,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(vertical = 14.dp).clickable { showAbout = true }
                            )
                        }
                    }
                    BottomNavigation(backgroundColor = Panel, elevation = 8.dp) {
                        BottomNavigationItem(
                            selected = nav == "rank",
                            onClick = { nav = "rank" },
                            icon = { Text("榜", fontSize = 15.sp) },
                            label = { Text("榜单", fontSize = 10.sp) },
                            selectedContentColor = Accent,
                            unselectedContentColor = TextMuted
                        )
                        BottomNavigationItem(
                            selected = nav == "star",
                            onClick = { nav = "star" },
                            icon = { Text("★", fontSize = 17.sp) },
                            label = { Text("自选", fontSize = 10.sp) },
                            selectedContentColor = Accent,
                            unselectedContentColor = TextMuted
                        )
                        BottomNavigationItem(
                            selected = false,
                            onClick = { showAlerts = true },
                            icon = { Text("预${if (viewModel.alerts.isNotEmpty()) " ${viewModel.alerts.size}" else ""}", fontSize = 13.sp) },
                            label = { Text("预警", fontSize = 10.sp) },
                            selectedContentColor = Accent,
                            unselectedContentColor = TextMuted
                        )
                        BottomNavigationItem(
                            selected = false,
                            onClick = { showAbout = true },
                            icon = { Text("ⓘ", fontSize = 17.sp) },
                            label = { Text("关于", fontSize = 10.sp) },
                            selectedContentColor = Accent,
                            unselectedContentColor = TextMuted
                        )
                    }
                }

                if (viewModel.toast.isNotEmpty()) {
                    Text(
                        viewModel.toast,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 82.dp)
                            .background(Color(0xEE263753), RoundedCornerShape(20.dp))
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    )
                }
            }
        }
    }

    detailKey?.let { key ->
        viewModel.sectors.find { it.key == key }?.let { sector ->
            DetailDialog(sector = sector, onDismiss = { detailKey = null })
        }
    }
    if (showSettings) {
        SettingsDialog(viewModel = viewModel, onDismiss = { showSettings = false })
    }
    if (showAlerts) {
        AlertsDialog(
            alerts = viewModel.alerts,
            threshold = viewModel.settings.threshold,
            onDismiss = { showAlerts = false },
            onOpen = { code ->
                showAlerts = false
                detailKey = code
            }
        )
    }
    if (showAbout) AboutDialog(onDismiss = { showAbout = false })
}

@Composable
private fun Header(
    clock: String,
    loading: Boolean,
    error: Boolean,
    lastUpdate: String,
    onRefresh: () -> Unit,
    onSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().background(Bg).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TinyDot(if (error) Gold else if (loading) Accent else DownGreen)
                Spacer(Modifier.width(6.dp))
                Text("板块雷达", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(7.dp))
                Text("KOTLIN", color = Accent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            Text("三市场机会捕捉 · 更新 $lastUpdate · 北京 $clock", color = TextMuted, fontSize = 10.sp)
        }
        IconButton(onClick = onRefresh, enabled = !loading) {
            if (loading) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Accent)
            else Text("↻", color = Accent, fontSize = 23.sp)
        }
        IconButton(onClick = onSettings) {
            Text("⚙", color = TextMuted, fontSize = 20.sp)
        }
    }
}

@Composable
private fun MarketTabs(selected: String, onSelect: (String) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        listOf("all" to "全部", "cn" to "A股", "hk" to "港股", "us" to "美股").forEach { (key, label) ->
            val active = selected == key
            Text(
                label,
                color = if (active) Color.White else TextMuted,
                fontSize = 12.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (active) Accent else Panel)
                    .clickable { onSelect(key) }
                    .padding(vertical = 8.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

@Composable
private fun MarketStateCard(states: Map<Market, MarketState>) {
    val cn = states[Market.CN] ?: return
    val tone = when (cn.tone) {
        "red" -> UpRed
        "green" -> DownGreen
        "blue" -> Accent
        else -> Gold
    }
    Card(
        backgroundColor = Panel,
        elevation = 0.dp,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("A股市场状态", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Pill(cn.text, tone)
                Spacer(Modifier.width(5.dp))
                Pill(sessionOf(Market.CN).label, Accent)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "${cn.unit}上涨 ${cn.up}/${cn.total}（${(cn.ratio * 100).roundToInt()}%）" +
                    (if (cn.concentration > 0.38) " · 前十大成交占比 ${(cn.concentration * 100).roundToInt()}%" else "") +
                    " · 节假日以交易所公告为准",
                color = TextMuted,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Market.values().forEach { market ->
                    states[market]?.let { state ->
                        Text(
                            "${market.label} ${state.up}/${state.total} ${state.text.substringBefore('（')}",
                            color = TextMuted,
                            fontSize = 9.sp,
                            modifier = Modifier.background(CardBg, RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterRow(tab: String, sub: String, sort: String, onSub: (String) -> Unit, onSort: () -> Unit) {
    val chips = when (tab) {
        "cn" -> listOf("all" to "全部", "行业" to "行业板块", "概念" to "概念板块")
        "hk" -> listOf("all" to "恒生行业/主题指数")
        "us" -> listOf("all" to "美股行业/主题ETF")
        else -> listOf("all" to "全市场", "行业" to "A股行业", "概念" to "A股概念", "hk" to "港股", "us" to "美股")
    }
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
            chips.forEach { (key, label) ->
                val active = sub == key
                Text(
                    label,
                    fontSize = 10.sp,
                    color = if (active) Color.White else TextMuted,
                    modifier = Modifier
                        .padding(end = 5.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (active) Accent.copy(alpha = 0.30f) else Panel)
                        .clickable { onSub(key) }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
        }
        val sortName = when (sort) {
            "pct" -> "涨幅"
            "vol" -> "量能"
            "breadth" -> "广度"
            else -> "综合评分"
        }
        Text(
            "排序：$sortName ▾",
            fontSize = 10.sp,
            color = Accent,
            modifier = Modifier.clickable(onClick = onSort).padding(start = 6.dp)
        )
    }
}

@Composable
private fun SectorCard(sector: SectorScore, rank: Int, starred: Boolean, onClick: () -> Unit, onStar: () -> Unit) {
    Card(
        backgroundColor = CardBg,
        elevation = 0.dp,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .then(if (sector.tier == "strong") Modifier.border(1.dp, UpRed.copy(alpha = 0.38f), RoundedCornerShape(12.dp)) else Modifier)
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        rank.toString(),
                        color = if (rank <= 3) UpRed else TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                sector.name,
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.width(5.dp))
                            Text("${sector.market.label}·${sector.kind}", color = Accent, fontSize = 9.sp)
                        }
                        Text(
                            if (sector.market == Market.CN) "涨 ${sector.upCount} / 跌 ${sector.downCount} · 主力 ${fmtPct(sector.netRatio)} · 领涨 ${sector.leader} ${fmtPct(sector.leaderPct)}"
                            else "样本上涨 ${(sector.breadth * 100).roundToInt()}% · 领涨 ${sector.leader} ${fmtPct(sector.leaderPct)}",
                            color = TextMuted,
                            fontSize = 9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    ScoreRing(sector.score)
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        fmtPct(sector.pct),
                        color = pctColor(sector.pct),
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Sparkline(sector.spark)
                    Spacer(Modifier.width(8.dp))
                    Pill(sector.tierLabel, tierColor(sector.tier))
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    sector.dims.forEach { dim ->
                        val ratio = (dim.value / dim.max).coerceIn(0.0, 1.0)
                        Column(modifier = Modifier.weight(1f).padding(end = 5.dp)) {
                            Text(dim.name, color = TextMuted, fontSize = 9.sp)
                            Text("${dim.value.fixed(0)}/${dim.max}", color = if (ratio >= 0.65) UpRed else TextPrimary, fontSize = 10.sp)
                            Spacer(Modifier.height(3.dp))
                            Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(Border, RoundedCornerShape(3.dp))) {
                                Box(modifier = Modifier.fillMaxWidth(ratio.toFloat()).height(3.dp).background(if (ratio >= 0.65) UpRed else Accent, RoundedCornerShape(3.dp)))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 30.dp)) {
                    sector.tags.take(4).forEach { SignalChip(it) }
                }
            }
            Text(
                if (starred) "★" else "☆",
                color = if (starred) Gold else TextMuted,
                fontSize = 21.sp,
                modifier = Modifier.align(Alignment.BottomEnd).clickable(onClick = onStar).padding(10.dp)
            )
        }
    }
}

@Composable
fun SmallButton(text: String, onClick: () -> Unit) {
    Text(
        text,
        color = Color.White,
        fontSize = 12.sp,
        modifier = Modifier.clip(RoundedCornerShape(7.dp)).background(Accent).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp)
    )
}
