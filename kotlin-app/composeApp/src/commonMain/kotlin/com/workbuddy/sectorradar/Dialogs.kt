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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

@Composable
private fun Sheet(title: String, subtitle: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.88f),
            shape = RoundedCornerShape(16.dp),
            color = Bg
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth().background(Panel).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(title, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(subtitle, color = TextMuted, fontSize = 11.sp)
                    }
                    Text(
                        "✕",
                        color = TextMuted,
                        fontSize = 19.sp,
                        modifier = Modifier.clickable(onClick = onDismiss).padding(6.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun InfoBox(text: String, color: Color = TextPrimary) {
    Text(
        text,
        color = color,
        fontSize = 12.sp,
        lineHeight = 19.sp,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).background(Panel, RoundedCornerShape(8.dp)).padding(12.dp)
    )
}

@Composable
fun DetailDialog(sector: SectorScore, onDismiss: () -> Unit) {
    Sheet(
        title = "${sector.name}  ${sector.code}",
        subtitle = "${sector.market.label} · ${sector.kind} · ${sector.score.fixed(1)} 分 · ${sector.tierLabel}",
        onDismiss = onDismiss
    ) {
        SectionTitle("评分拆解（满分 100）")
        sector.dims.forEach { dim ->
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(dim.name, color = TextPrimary, fontSize = 12.sp, modifier = Modifier.width(42.dp))
                    Box(modifier = Modifier.weight(1f).height(6.dp).background(Border, RoundedCornerShape(6.dp))) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((dim.value / dim.max).coerceIn(0.0, 1.0).toFloat())
                                .height(6.dp)
                                .background(scoreColor(sector.score), RoundedCornerShape(6.dp))
                        )
                    }
                    Text("${dim.value.fixed(1)}/${dim.max}", color = TextPrimary, fontSize = 11.sp, modifier = Modifier.width(58.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
                Text(dim.note, color = TextMuted, fontSize = 10.sp, modifier = Modifier.padding(start = 42.dp, top = 3.dp))
            }
        }

        SectionTitle("关键量价指标")
        InfoBox(
            "当日涨跌 ${fmtPct(sector.pct)} · 成交额 ${fmtMoney(sector.amount)}\n" +
                "近5日 ${fmtPct(sector.ret5)} · 近20日 ${fmtPct(sector.ret20)} · 量比 ${sector.volRatio.fixed(2)}×\n" +
                "20日高低分位 ${(sector.position * 100).roundToInt()}% · " +
                if (sector.market == Market.CN) "涨跌家数 ${sector.upCount}/${sector.downCount} · 主力净额 ${fmtMoney(sector.netInflow)}"
                else "代表样本上涨占比 ${(sector.breadth * 100).roundToInt()}%"
        )

        SectionTitle("触发信号")
        if (sector.tags.isEmpty()) InfoBox("暂无突出信号", TextMuted)
        else Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            sector.tags.forEach { SignalChip(it) }
        }

        SectionTitle("确认与失效条件")
        InfoBox(sector.confirm)
        InfoBox(sector.invalid, Gold)

        if (sector.samples.isNotEmpty()) {
            SectionTitle("代表成分股（样本 ${sector.samples.size} 只，用于估算广度）")
            Card(backgroundColor = Panel, elevation = 0.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(10.dp)) {
                    sector.samples.take(6).forEach { sample ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                            Text("${sample.name}  ${sample.secid}", color = TextPrimary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                            Text(fmtPct(sample.pct), color = pctColor(sample.pct), fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        SectionTitle("数据口径与时点")
        InfoBox(
            "来源：东方财富公开行情接口 · ${sector.market.label} · ${sector.kind} ${sector.code} · 抓取时间 ${bjClock()}（北京时间）\n" +
                "交易状态：${if (sector.sessionOpen) "盘中实时（收盘前量能为折算值）" else "休市/最近交易日数据"}" +
                if (sector.market != Market.CN) "\n说明：港美股无板块级主力资金流与全成分涨跌家数，本模型采用代表成分股样本广度 + 量价共振代理，不等同于真实资金净流入。" else ""
        )
        Spacer(Modifier.height(10.dp))
        InfoBox(DISCLAIMER_TEXT, TextMuted)
    }
}

@Composable
fun SettingsDialog(viewModel: RadarViewModel, onDismiss: () -> Unit) {
    var threshold by remember { mutableStateOf(viewModel.settings.threshold.toFloat()) }
    var interval by remember { mutableStateOf(viewModel.settings.interval) }
    var limit by remember { mutableStateOf(viewModel.settings.limit) }
    Sheet(title = "设置与模型说明", subtitle = "评分、预警与刷新节奏", onDismiss = onDismiss) {
        SectionTitle("机会预警分数线：${threshold.roundToInt()} 分")
        Slider(
            value = threshold,
            onValueChange = { threshold = it },
            valueRange = 60f..90f,
            steps = 29,
            colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Border)
        )
        Text("评分达到该值即记录预警", color = TextMuted, fontSize = 10.sp)

        SectionTitle("自动刷新间隔（休市自动降频至 5 分钟）")
        ChoiceRow(options = listOf(30 to "30 秒", 60 to "60 秒", 180 to "3 分钟"), selected = interval, onSelect = { interval = it })

        SectionTitle("榜单显示条数（仅影响展示）")
        ChoiceRow(options = listOf(20 to "20 条", 40 to "40 条", 80 to "80 条"), selected = limit, onSelect = { limit = it })

        Row(modifier = Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallButton("保存设置") {
                viewModel.updateSettings(Settings(threshold.roundToInt(), interval, limit))
                onDismiss()
            }
            Text(
                "清空预警",
                color = TextMuted,
                fontSize = 12.sp,
                modifier = Modifier.clip(RoundedCornerShape(7.dp)).border(1.dp, Border, RoundedCornerShape(7.dp)).clickable {
                    viewModel.clearAlerts()
                    onDismiss()
                }.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        SectionTitle("评分权重说明")
        InfoBox(
            "动量 28 分（当日涨幅 + 近5日涨幅）\n" +
                "量能 22 分（成交额 / 近5日均额，盘中按已交易时长折算）\n" +
                "广度 20 分（A股为板块涨跌家数占比；港美股为代表样本上涨占比）\n" +
                "资金/共振 18 分（A股为主力净占比；港美股为量价共振代理）\n" +
                "位置/拥挤 12 分（20日高低分位，高位拥挤扣分）\n\n" +
                "分档：≥78 强机会 · 65–77.9 关注 · 50–64.9 观察 · <50 偏弱。单日信号不能直接改变配置判断，需结合确认标准与连续性。"
        )
        InfoBox(DISCLAIMER_TEXT, TextMuted)
    }
}

@Composable
private fun ChoiceRow(options: List<Pair<Int, String>>, selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            val active = selected == value
            Text(
                label,
                color = if (active) Color.White else TextMuted,
                fontSize = 12.sp,
                modifier = Modifier.clip(RoundedCornerShape(7.dp)).background(if (active) Accent else Panel).clickable { onSelect(value) }.padding(horizontal = 13.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
fun AlertsDialog(alerts: List<AlertItem>, threshold: Int, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    Sheet(title = "信号预警", subtitle = "盘中分级提醒 · 非投资建议", onDismiss = onDismiss) {
        SectionTitle("预警记录（最近 ${alerts.size} 条）")
        if (alerts.isEmpty()) {
            InfoBox("暂无预警。当板块评分达到 $threshold 分或出现盘中异动时会自动记录。", TextMuted)
        } else {
            alerts.forEach { alert ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).background(Panel, RoundedCornerShape(8.dp)).clickable { onOpen("${alert.market}:${alert.code}") }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${alert.name}  ${alert.code}", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text("${alert.time} · ${alert.msg}", color = TextMuted, fontSize = 10.sp)
                    }
                    Text(fmtPct(alert.pct), color = pctColor(alert.pct), fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        InfoBox(DISCLAIMER_TEXT, TextMuted)
    }
}

@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    Sheet(title = "关于与免责声明", subtitle = "数据口径 · 模型边界 · 风险提示", onDismiss = onDismiss) {
        InfoBox(
            "板块雷达 · Kotlin Multiplatform 原生版（$PLATFORM_NAME）\n\n" +
                "覆盖 A股行业/概念板块（东方财富实时板块行情，含主力净流入与涨跌家数）、恒生行业/主题指数、美股行业/主题 ETF。\n" +
                "每轮扫描先按快照初筛，再拉取近 65 个交易日日 K 线，按动量/量能/广度/资金共振/位置拥挤五个维度打分排序。盘中按已交易时长折算量能，避免午间误判为缩量。\n\n" +
                "港美股因缺少板块级主力资金流与全成分涨跌家数，使用已核实的代表成分股样本（每板块 3–6 只）估算广度，并以量价共振作为资金代理口径，界面中均明确标注。\n\n" +
                "交易时段按北京时间判断：A股 9:30–11:30 / 13:00–15:00；港股 9:30–12:00 / 13:00–16:00；美股 21:30–04:00（冬令时）/ 22:30–05:00（夏令时）。各交易所节假日休市以官方公告为准。"
        )
        SectionTitle("免责声明")
        InfoBox(DISCLAIMER_TEXT, TextMuted)
    }
}
