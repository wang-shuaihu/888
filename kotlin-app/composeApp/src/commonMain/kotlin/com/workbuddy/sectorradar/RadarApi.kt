package com.workbuddy.sectorradar

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.min

private val QUOTE_HOSTS = listOf("push2.eastmoney.com", "1.push2.eastmoney.com", "82.push2.eastmoney.com")
private val HIS_HOSTS = listOf("push2his.eastmoney.com", "82.push2his.eastmoney.com", "1.push2his.eastmoney.com", "82.push2.eastmoney.com")
private val BLOCK_CONCEPT = Regex("昨日|连板|融资融券|深股通|沪股通|机构重仓|基金重仓|社保|QFII|转融券|标普|富时|MSCI|AH股|创业板综|科创板次新|次新股|破净|高送转|预盈|预增|年报|季报|中报|送转|十大流通股东|股权激励|回购增持|举牌|参股|新股|解禁")

private fun JsonElement?.asDouble(): Double = when (this) {
    is JsonPrimitive -> doubleOrNull ?: content.toDoubleOrNull() ?: 0.0
    else -> 0.0
}

private fun JsonElement?.asInt(): Int = asDouble().toInt()
private fun JsonElement?.asString(): String? = when (this) {
    null, JsonNull -> null
    is JsonPrimitive -> content
    else -> toString()
}

private fun JsonObject.diffRows(): List<JsonObject> {
    val data = this["data"] as? JsonObject ?: return emptyList()
    return when (val diff = data["diff"]) {
        is JsonArray -> diff.mapNotNull { it as? JsonObject }
        is JsonObject -> diff.values.mapNotNull { it as? JsonObject }
        else -> emptyList()
    }
}

class RadarApi {
    private val json = Json { ignoreUnknownKeys = true }
    private var hostCursor = 0
    private val klineCache = mutableMapOf<String, Pair<Long, List<Bar>>>()

    private fun urls(path: String, hosts: List<String>, query: String): List<String> {
        val order = hosts.indices.map { hosts[(hostCursor + it) % hosts.size] }
        return order.map { "https://$it$path$query" }
    }

    private suspend fun httpGet(candidates: List<String>): JsonObject {
        hostCursor = (hostCursor + 1) % QUOTE_HOSTS.size
        var lastError: Exception = IllegalStateException("无可用行情节点")
        repeat(2) { round ->
            for (url in candidates) {
                try {
                    val body = withContext(Dispatchers.IO) { PlatformHttp.get(url) }
                    return json.parseToJsonElement(body).jsonObject
                } catch (e: Exception) {
                    lastError = e
                }
            }
            if (round == 0) delay(400)
        }
        throw lastError
    }

    private suspend fun qClist(fs: String, fields: String): List<JsonObject> {
        val encodedFs = fs.replace(":", "%3A").replace("+", "%2B").replace(",", "%2C")
        suspend fun page(pn: Int): JsonObject = httpGet(
            urls("/api/qt/clist/get", QUOTE_HOSTS, "?pn=$pn&pz=100&po=1&np=1&fltt=2&invt=2&fid=f3&fs=$encodedFs&fields=$fields")
        )
        val first = page(1)
        val rows = first.diffRows().toMutableList()
        val data = first["data"] as? JsonObject
        val total = min(data?.get("total").asDouble(), 800.0)
        val pages = min(8, ceil(total / 100.0).toInt())
        for (p in 2..pages) {
            try {
                rows += page(p).diffRows()
            } catch (_: Exception) {
                // Keep already fetched pages; breadth remains best-effort if one page fails.
            }
        }
        return rows
    }

    private suspend fun qUlist(secids: List<String>, fields: String): List<JsonObject> {
        val rows = mutableListOf<JsonObject>()
        for (chunk in secids.chunked(50)) {
            try {
                rows += httpGet(
                    urls("/api/qt/ulist.np/get", QUOTE_HOSTS, "?fltt=2&invt=2&secids=${chunk.joinToString(",")}&fields=$fields")
                ).diffRows()
            } catch (_: Exception) {
                // One chunk failing must not blank all other markets.
            }
        }
        return rows
    }

    private suspend fun qKline(secid: String): List<Bar> {
        val now = Clock.System.now().toEpochMilliseconds()
        val cached = klineCache[secid]
        if (cached != null && now - cached.first < 300_000) return cached.second
        return try {
            val root = httpGet(
                urls(
                    "/api/qt/stock/kline/get", HIS_HOSTS,
                    "?secid=$secid&fields1=f1,f2,f3,f4,f5,f6&fields2=f51,f52,f53,f54,f55,f56,f57,f58&klt=101&fqt=0&end=20500101&lmt=65"
                )
            )
            val data = root["data"] as? JsonObject
            val lines = data?.get("klines") as? JsonArray ?: JsonArray(emptyList())
            val bars = lines.mapNotNull { element ->
                val p = element.asString()?.split(',') ?: return@mapNotNull null
                if (p.size < 7) return@mapNotNull null
                Bar(
                    date = p[0],
                    open = p[1].toDoubleOrNull() ?: 0.0,
                    close = p[2].toDoubleOrNull() ?: 0.0,
                    high = p[3].toDoubleOrNull() ?: 0.0,
                    low = p[4].toDoubleOrNull() ?: 0.0,
                    volume = p[5].toDoubleOrNull() ?: 0.0,
                    amount = p[6].toDoubleOrNull() ?: 0.0
                )
            }
            klineCache[secid] = now to bars
            bars
        } catch (_: Exception) {
            cached?.second ?: emptyList()
        }
    }

    private fun cnPre(row: JsonObject): Double {
        val amount = row["f6"].asDouble()
        val up = row["f104"].asInt()
        val down = row["f105"].asInt()
        val total = up + down
        return row["f3"].asDouble() * 3.0 +
            row["f184"].asDouble().coerceIn(-10.0, 30.0) * 0.6 +
            (if (total > 0) up.toDouble() / total else 0.5) * 20.0 +
            (log10(amount + 1.0) - 7.0).coerceIn(0.0, 4.0) * 2.0
    }

    private fun cleanCn(rows: List<JsonObject>) = rows.filter {
        it["f12"].asString()?.isNotBlank() == true &&
            it["f14"].asString()?.isNotBlank() == true &&
            it["f3"] is JsonPrimitive && it["f3"]?.asString() != "-" &&
            it["f6"] is JsonPrimitive && it["f6"]?.asString() != "-" &&
            it["f6"].asDouble() > 5e7
    }

    suspend fun scan(): ScanResult = coroutineScope {
        val cnFields = "f12,f14,f2,f3,f6,f62,f104,f105,f128,f136,f184,f207,f222"
        val hkUsFields = "f12,f13,f14,f2,f3,f5,f6,f15,f16,f17,f18"
        val allStockIds = (HK_SECTORS.flatMap { it.basket } + US_SECTORS.flatMap { it.basket }).distinct()

        val industryDeferred = async { qClist("m:90+t:2", cnFields) }
        val conceptDeferred = async { qClist("m:90+t:3", cnFields) }
        val hkDeferred = async { qUlist(HK_SECTORS.map { it.secid }, hkUsFields) }
        val usDeferred = async { qUlist(US_SECTORS.map { it.secid }, hkUsFields) }
        val stocksDeferred = async { qUlist(allStockIds, "f12,f13,f14,f3") }

        val industry = industryDeferred.await()
        val concept = conceptDeferred.await()
        val hkRows = hkDeferred.await()
        val usRows = usDeferred.await()
        val stockRows = stocksDeferred.await()
        if (industry.isEmpty() && concept.isEmpty() && hkRows.isEmpty() && usRows.isEmpty() && stockRows.isEmpty()) {
            throw IllegalStateException("行情接口返回为空")
        }

        val stockMap = stockRows.associateBy(
            { "${it["f13"].asInt()}.${it["f12"].asString()}" },
            { SampleStock("", it["f14"].asString() ?: "-", it["f3"].asDouble()) }
        )

        val indClean = cleanCn(industry)
        val conClean = cleanCn(concept).filter { !BLOCK_CONCEPT.containsMatchIn(it["f14"].asString() ?: "") }
        val topInd = indClean.sortedByDescending { cnPre(it) }.take(24)
        val topCon = conClean.sortedByDescending { cnPre(it) }.take(14)
        val industrySet = topInd.toSet()

        val cnRaw = (topInd + topCon).map { row ->
            val up = row["f104"].asInt()
            val down = row["f105"].asInt()
            val total = up + down
            RawSector(
                market = Market.CN,
                kind = if (row in industrySet) "行业" else "概念",
                code = row["f12"].asString() ?: "-",
                name = row["f14"].asString() ?: "-",
                secid = "90.${row["f12"].asString()}",
                pct = row["f3"].asDouble(),
                amount = row["f6"].asDouble(),
                price = row["f2"].asDouble(),
                netInflow = row["f62"].asDouble(),
                netRatio = row["f184"].asDouble(),
                upCount = up,
                downCount = down,
                breadth = if (total > 0) up.toDouble() / total else 0.5,
                leader = row["f128"].asString() ?: row["f207"].asString() ?: "-",
                leaderPct = if (row["f136"] != null) row["f136"].asDouble() else row["f222"].asDouble(),
                secondLeader = row["f207"].asString() ?: "-",
                secondLeaderPct = row["f222"].asDouble()
            )
        }

        val bySecid = (hkRows + usRows).associateBy { "${it["f13"].asInt()}.${it["f12"].asString()}" }
        fun buildProxy(defs: List<SectorDef>, market: Market): List<RawSector> = defs.map { def ->
            val row = bySecid[def.secid]
            val samples = def.basket.map { secid ->
                val quote = stockMap[secid]
                SampleStock(secid, quote?.name ?: BASKET_NAMES[secid] ?: secid.substringAfter('.'), quote?.pct ?: 0.0)
            }.filter { it.pct != 0.0 || stockMap.containsKey(it.secid) }
            val up = samples.count { it.pct > 0 }
            val sorted = samples.sortedByDescending { it.pct }
            RawSector(
                market = market,
                kind = if (market == Market.HK) "恒生指数" else "行业ETF",
                code = def.code,
                name = def.name,
                secid = def.secid,
                pct = row?.get("f3").asDouble(),
                amount = row?.get("f6").asDouble(),
                price = row?.get("f2").asDouble(),
                breadth = if (samples.isNotEmpty()) up.toDouble() / samples.size else 0.5,
                medianPct = median(samples.map { it.pct }),
                leader = sorted.firstOrNull()?.name ?: "-",
                leaderPct = sorted.firstOrNull()?.pct ?: 0.0,
                secondLeader = sorted.getOrNull(1)?.name ?: "-",
                secondLeaderPct = sorted.getOrNull(1)?.pct ?: 0.0,
                samples = sorted
            )
        }
        val hkRaw = buildProxy(HK_SECTORS, Market.HK)
        val usRaw = buildProxy(US_SECTORS, Market.US)

        val indUp = indClean.count { it["f3"].asDouble() > 0 }
        val indRatio = if (indClean.isNotEmpty()) indUp.toDouble() / indClean.size else 0.0
        val topAmount = indClean.sortedByDescending { it["f6"].asDouble() }.take(10).sumOf { it["f6"].asDouble() }
        val allAmount = indClean.sumOf { it["f6"].asDouble() }
        val concentration = if (allAmount > 0) topAmount / allAmount else 0.0
        val marketStates = mapOf(
            Market.CN to makeMarketState(indRatio, concentration, indClean.size, indUp, "行业板块"),
            Market.HK to makeMarketState(hkRaw.count { it.pct > 0 }.toDouble() / hkRaw.size.coerceAtLeast(1), 0.0, hkRaw.size, hkRaw.count { it.pct > 0 }, "恒生行业指数"),
            Market.US to makeMarketState(usRaw.count { it.pct > 0 }.toDouble() / usRaw.size.coerceAtLeast(1), 0.0, usRaw.size, usRaw.count { it.pct > 0 }, "行业ETF")
        )

        val raws = cnRaw + hkRaw + usRaw
        val semaphore = Semaphore(4)
        val klines = raws.map { raw ->
            async { semaphore.withPermit { qKline(raw.secid) } }
        }.map { it.await() }

        ScanResult(
            sectors = raws.mapIndexed { index, raw -> scoreSector(raw, klines[index], sessionOf(raw.market)) },
            marketStates = marketStates,
            cnIndustryCount = indClean.size,
            cnConceptCount = conClean.size
        )
    }
}
