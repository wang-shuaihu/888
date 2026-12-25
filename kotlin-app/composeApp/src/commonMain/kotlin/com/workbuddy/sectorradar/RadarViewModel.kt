package com.workbuddy.sectorradar

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlin.math.floor

class RadarViewModel(
    private val store: KeyValueStore,
    private val api: RadarApi = RadarApi()
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    var settings by mutableStateOf(Settings())
        private set
    var stars by mutableStateOf<Map<String, Boolean>>(emptyMap())
        private set
    var alerts by mutableStateOf<List<AlertItem>>(emptyList())
        private set
    var sectors by mutableStateOf<List<SectorScore>>(emptyList())
        private set
    var marketStates by mutableStateOf<Map<Market, MarketState>>(emptyMap())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf("")
        private set
    var lastUpdate by mutableStateOf("尚未更新")
        private set
    var toast by mutableStateOf("")
        private set
    var newScoreAlerts by mutableStateOf(0)
        private set

    init {
        try {
            val raw = store.read()
            if (!raw.isNullOrBlank()) {
                val data = json.decodeFromString(StoreData.serializer(), raw)
                settings = data.settings
                stars = data.stars
                alerts = data.alerts.take(40)
            }
        } catch (_: Exception) {
            // Corrupt or older settings fall back to safe defaults.
        }
    }

    private fun save() {
        try {
            store.write(json.encodeToString(StoreData.serializer(), StoreData(settings, stars, alerts.take(40))))
        } catch (_: Exception) {
            // Scanning remains available if persistence fails.
        }
    }

    fun refresh(onFinished: ((Boolean) -> Unit)? = null) {
        if (loading) return
        loading = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.Default) { api.scan() }
                sectors = result.sectors
                marketStates = result.marketStates
                lastUpdate = bjClock()
                error = ""
                detectAlerts(result.sectors)
                onFinished?.invoke(true)
            } catch (e: Exception) {
                error = "行情数据获取失败：${e.message ?: "网络异常"}，请检查网络后重试。"
                onFinished?.invoke(false)
            } finally {
                loading = false
            }
        }
    }

    private fun detectAlerts(list: List<SectorScore>) {
        val today = bjDateStr()
        val current = alerts.toMutableList()
        var added = 0
        newScoreAlerts = 0
        for (sector in list) {
            if (sector.score < settings.threshold) continue
            val id = "score:${sector.key}:$today"
            if (current.any { it.id == id }) continue
            current.add(0, AlertItem(id, bjClock(), sector.market.code, sector.code, sector.name, sector.score, sector.pct, "评分 ${sector.score.fixed(1)} 达到预警线，${fmtPct(sector.pct)}"))
            added++
            newScoreAlerts++
        }
        for (sector in list) {
            if (!sector.sessionOpen) continue
            val threshold = if (sector.market == Market.CN) 4.0 else if (sector.market == Market.HK) 3.0 else 2.0
            if (sector.pct < threshold) continue
            val id = "move:${sector.key}:$today:${floor(sector.pct).toInt()}"
            if (current.any { it.id == id }) continue
            current.add(0, AlertItem(id, bjClock(), sector.market.code, sector.code, sector.name, sector.score, sector.pct, "盘中异动 ${fmtPct(sector.pct)}，量比 ${sector.volRatio.fixed(1)}×"))
            added++
        }
        if (added > 0) {
            alerts = current.take(40)
            save()
        }
    }

    fun toggleStar(sector: SectorScore) {
        val next = stars.toMutableMap()
        next[sector.key] = !(stars[sector.key] ?: false)
        stars = next
        save()
        showToast(if (stars[sector.key] == true) "已加入自选" else "已取消自选")
    }

    fun updateSettings(value: Settings) {
        settings = value
        save()
        showToast("设置已保存")
    }

    fun clearAlerts() {
        alerts = emptyList()
        newScoreAlerts = 0
        save()
        showToast("预警已清空")
    }

    fun showToast(message: String) {
        toast = message
        scope.launch {
            delay(2400)
            if (toast == message) toast = ""
        }
    }

    fun visibleSectors(
        tab: String,
        sub: String,
        sort: String,
        nav: String,
        onlyStar: Boolean
    ): List<SectorScore> {
        var list = sectors
        if (nav == "star" || onlyStar) {
            list = list.filter { stars[it.key] == true }
        } else if (tab != "all") {
            list = list.filter { it.market.code == tab }
        }
        if (sub != "all") {
            list = list.filter {
                if (sub == "行业" || sub == "概念") it.market == Market.CN && it.kind == sub
                else it.market.code == sub
            }
        }
        list = when (sort) {
            "pct" -> list.sortedByDescending { it.pct }
            "vol" -> list.sortedByDescending { it.volRatio }
            "breadth" -> list.sortedByDescending { it.breadth }
            else -> list.sortedByDescending { it.score }
        }
        return list.take(settings.limit)
    }

    fun close() = scope.cancel()
}
