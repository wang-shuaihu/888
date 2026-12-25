package com.workbuddy.sectorradar

import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

fun scoreSector(raw: RawSector, bars: List<Bar>, session: Session): SectorScore {
    val n = bars.size
    val last = bars.lastOrNull()
    val prev5 = if (n > 5) bars[n - 6].close else last?.close ?: 0.0
    val prev20 = if (n > 20) bars[n - 21].close else bars.firstOrNull()?.close ?: 0.0
    val win20 = if (n > 0) bars.takeLast(20) else emptyList()
    val hi20 = win20.maxOfOrNull { it.high } ?: 0.0
    val lo20 = win20.minOfOrNull { it.low } ?: 0.0
    val previousAmounts = if (n > 5) win20.takeLast(6).dropLast(1) else emptyList()
    val avg5Amount = if (previousAmounts.isNotEmpty()) {
        previousAmounts.sumOf { it.amount } / min(5, win20.size - 1)
    } else 0.0
    val ret5 = if (prev5 != 0.0 && last != null) (last.close / prev5 - 1.0) * 100.0 else 0.0
    val ret20 = if (prev20 != 0.0 && last != null) (last.close / prev20 - 1.0) * 100.0 else 0.0
    val volRatio = if (avg5Amount > 0 && raw.amount > 0) raw.amount / (avg5Amount * session.progress) else 1.0
    val pos = if (hi20 > lo20 && last != null) ((last.close - lo20) / (hi20 - lo20)).coerceIn(0.0, 1.0) else 0.5
    val hasKline = n >= 6

    // 1) Momentum: 28 points
    val pctPart = ((raw.pct + 1.0) / 6.0).coerceIn(0.0, 1.0) * 16.0
    val ret5Part = ((ret5 + 2.0) / 12.0).coerceIn(0.0, 1.0) * 12.0
    val momentum = pctPart + ret5Part

    // 2) Volume: 22 points
    val volume = ((volRatio - 0.6) / 1.6).coerceIn(0.0, 1.0) * 22.0

    // 3) Breadth: 20 points
    val breadth = ((raw.breadth - 0.25) / 0.65).coerceIn(0.0, 1.0) * 20.0

    // 4) Flow / price-volume resonance: 18 points
    val flow: Double
    val flowNote: String
    if (raw.market == Market.CN) {
        flow = ((raw.netRatio + 2.0) / 12.0).coerceIn(0.0, 1.0) * 18.0
        flowNote = "主力净占比 ${fmtPct(raw.netRatio)}（净额 ${fmtMoney(raw.netInflow)}）"
    } else {
        val vr = (volRatio / 1.6).coerceIn(0.0, 1.0) * 9.0
        val bp = ((raw.medianPct + 1.0) / 5.0).coerceIn(0.0, 1.0) * 9.0
        flow = vr + bp
        flowNote = "量价共振代理（放量 ${volRatio.fixed(2)}×，样本中位 ${fmtPct(raw.medianPct)}）"
    }

    // 5) Position / crowding: 12 points, with crowding deductions
    var position = when {
        pos >= 0.45 && pos <= 0.82 -> 12.0
        pos >= 0.22 && pos < 0.45 -> 9.0
        pos > 0.82 && pos <= 0.92 -> 7.0
        else -> 4.0
    }
    val crowdPenalty = (if (ret20 > 25) 4.0 else 0.0) + (if (pos > 0.94) 3.0 else 0.0)
    position = (position - crowdPenalty).coerceIn(0.0, 12.0)

    val total = (round((momentum + volume + breadth + flow + position) * 10.0) / 10.0).coerceIn(0.0, 100.0)
    val tier = when {
        total >= 78 -> "strong"
        total >= 65 -> "watch"
        total >= 50 -> "observe"
        else -> "weak"
    }
    val tierLabel = when (tier) {
        "strong" -> "强机会"
        "watch" -> "关注"
        "observe" -> "观察"
        else -> "偏弱"
    }

    val tags = mutableListOf<SignalTag>()
    val bigPct = if (raw.market == Market.CN) 3.0 else 1.5
    if (raw.pct >= bigPct) tags += SignalTag("日内领涨", "good")
    if (volRatio >= 1.5) tags += SignalTag("明显放量 ${volRatio.fixed(1)}×", "good")
    if (raw.breadth >= 0.75) tags += SignalTag(if (raw.market == Market.CN) "个股普涨" else "样本普涨", "good")
    if (raw.market == Market.CN && raw.netRatio >= 5) tags += SignalTag("主力净流入", "good")
    if (pos >= 0.22 && pos <= 0.78 && ret20 < 12) tags += SignalTag("低位启动")
    if (ret5 >= 4) tags += SignalTag("5日动能延续")
    if (pos >= 0.93 || ret20 >= 25) tags += SignalTag("高位拥挤·防追高", "risk")
    if (raw.breadth < 0.35 && raw.pct > 0) tags += SignalTag("广度偏弱·或为少数拉动", "risk")
    if (!hasKline) tags += SignalTag("历史K线缺失·评分部分可用", "risk")

    val confirm = "确认标准：收盘涨幅维持 ${if (raw.market == Market.CN) "≥2%" else "≥1%"}" +
        "、量能不低于近5日均量${if (session.progress < 1) "（按已交易时长折算）" else ""}" +
        "、${if (raw.market == Market.CN) "板块上涨家数占比 >55%" else "代表样本上涨占比 >60%"}" +
        "${if (raw.market == Market.CN) "，且主力净占比不转负" else "，且量价保持同向"}。"
    val invalid = "失效条件：跌破当日开盘/昨日收盘，或量能回落至 1.0× 以下、上涨占比快速掉到 40% 以下；" +
        "高位拥挤信号出现时不宜追涨，需等待回踩确认。"

    val breadthNote = if (raw.market == Market.CN) {
        "上涨 ${raw.upCount} / 下跌 ${raw.downCount}"
    } else {
        "代表样本上涨占比 ${kotlin.math.round(raw.breadth * 100).toInt()}%"
    }

    return SectorScore(
        key = "${raw.market.code}:${raw.code}",
        market = raw.market,
        code = raw.code,
        name = raw.name,
        secid = raw.secid,
        kind = raw.kind,
        pct = raw.pct,
        amount = raw.amount,
        price = raw.price,
        netInflow = raw.netInflow,
        netRatio = raw.netRatio,
        upCount = raw.upCount,
        downCount = raw.downCount,
        breadth = raw.breadth,
        medianPct = raw.medianPct,
        leader = raw.leader,
        leaderPct = raw.leaderPct,
        samples = raw.samples,
        score = total,
        tier = tier,
        tierLabel = tierLabel,
        tags = tags,
        ret5 = ret5,
        ret20 = ret20,
        volRatio = volRatio,
        position = pos,
        confirm = confirm,
        invalid = invalid,
        sessionOpen = session.open,
        hasKline = hasKline,
        dims = listOf(
            Dimension("动量", momentum, 28, "当日 ${fmtPct(raw.pct)}，近5日 ${fmtPct(ret5)}"),
            Dimension("量能", volume, 22, "量比 ${volRatio.fixed(2)}×（对比近5日均额）"),
            Dimension("广度", breadth, 20, breadthNote),
            Dimension(if (raw.market == Market.CN) "资金" else "共振", flow, 18, flowNote),
            Dimension("位置", position, 12, "20日区间分位 ${kotlin.math.round(pos * 100).toInt()}%${if (crowdPenalty > 0) "（含拥挤扣分）" else ""}")
        ),
        spark = bars.takeLast(12).map { it.close }
    )
}

fun makeMarketState(ratio: Double, concentration: Double, total: Int, up: Int, unit: String): MarketState {
    val (text, tone) = when {
        ratio >= 0.8 -> "全面扩散（健康）" to "red"
        concentration > 0.38 && ratio < 0.7 -> "局部抱团（防集中）" to "blue"
        ratio >= 0.55 -> "温和扩散（偏强）" to "red"
        ratio >= 0.35 -> "结构分化（震荡）" to ""
        else -> "普遍转弱（防守）" to "green"
    }
    return MarketState(text, tone, ratio, total, up, unit, concentration)
}

@Suppress("UNUSED_PARAMETER")
private fun mathKeep(a: Double, b: Double) = max(a, b)
