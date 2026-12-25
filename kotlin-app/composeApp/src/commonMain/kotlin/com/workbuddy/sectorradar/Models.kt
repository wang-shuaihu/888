package com.workbuddy.sectorradar

import kotlinx.serialization.Serializable

enum class Market(val code: String, val label: String) {
    CN("cn", "A股"), HK("hk", "港股"), US("us", "美股")
}

data class SectorDef(
    val code: String,
    val name: String,
    val secid: String,
    val basket: List<String>
)

data class SampleStock(val secid: String, val name: String, val pct: Double)

data class RawSector(
    val market: Market,
    val kind: String,
    val code: String,
    val name: String,
    val secid: String,
    val pct: Double,
    val amount: Double,
    val price: Double,
    val netInflow: Double = 0.0,
    val netRatio: Double = 0.0,
    val upCount: Int = 0,
    val downCount: Int = 0,
    val breadth: Double = 0.5,
    val medianPct: Double = 0.0,
    val leader: String = "-",
    val leaderPct: Double = 0.0,
    val secondLeader: String = "-",
    val secondLeaderPct: Double = 0.0,
    val samples: List<SampleStock> = emptyList()
)

data class Bar(
    val date: String,
    val open: Double,
    val close: Double,
    val high: Double,
    val low: Double,
    val volume: Double,
    val amount: Double
)

data class Dimension(val name: String, val value: Double, val max: Int, val note: String)
data class SignalTag(val text: String, val tone: String = "")
data class Session(val open: Boolean, val progress: Double, val label: String)

data class SectorScore(
    val key: String,
    val market: Market,
    val code: String,
    val name: String,
    val secid: String,
    val kind: String,
    val pct: Double,
    val amount: Double,
    val price: Double,
    val netInflow: Double,
    val netRatio: Double,
    val upCount: Int,
    val downCount: Int,
    val breadth: Double,
    val medianPct: Double,
    val leader: String,
    val leaderPct: Double,
    val samples: List<SampleStock>,
    val score: Double,
    val tier: String,
    val tierLabel: String,
    val tags: List<SignalTag>,
    val ret5: Double,
    val ret20: Double,
    val volRatio: Double,
    val position: Double,
    val confirm: String,
    val invalid: String,
    val sessionOpen: Boolean,
    val hasKline: Boolean,
    val dims: List<Dimension>,
    val spark: List<Double>
)

data class MarketState(
    val text: String,
    val tone: String,
    val ratio: Double,
    val total: Int,
    val up: Int,
    val unit: String,
    val concentration: Double
)

data class ScanResult(
    val sectors: List<SectorScore>,
    val marketStates: Map<Market, MarketState>,
    val cnIndustryCount: Int,
    val cnConceptCount: Int
)

@Serializable
data class Settings(
    val threshold: Int = 75,
    val interval: Int = 60,
    val limit: Int = 40
)

@Serializable
data class AlertItem(
    val id: String,
    val time: String,
    val market: String,
    val code: String,
    val name: String,
    val score: Double,
    val pct: Double,
    val msg: String
)

@Serializable
data class StoreData(
    val settings: Settings = Settings(),
    val stars: Map<String, Boolean> = emptyMap(),
    val alerts: List<AlertItem> = emptyList()
)

const val DISCLAIMER_TEXT = "免责声明：以上内容基于公开数据和量化分析，仅供参考，不构成投资建议。市场有风险，投资需谨慎。任何投资决策应结合个人风险承受能力、资金状况和投资目标独立判断，必要时咨询持牌专业机构。过往表现不预示未来收益。"
