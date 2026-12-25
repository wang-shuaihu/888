package com.workbuddy.sectorradar

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.runBlocking

fun main(args: Array<String>) {
    if (args.contains("--smoke")) {
        runBlocking {
            println("[SMOKE] Fetching live sector data...")
            val result = RadarApi().scan()
            println("[SMOKE] sectors=${result.sectors.size}, CN industry=${result.cnIndustryCount}, concepts=${result.cnConceptCount}")
            Market.values().forEach { market ->
                val state = result.marketStates[market]
                println("[SMOKE] ${market.label}: ${state?.up}/${state?.total} ${state?.text}")
            }
            result.sectors.sortedByDescending { it.score }.take(8).forEach {
                println("[SMOKE] ${it.key} ${it.name} score=${it.score} pct=${it.pct} kline=${it.hasKline}")
            }
            check(result.sectors.isNotEmpty()) { "No sectors returned" }
            check(result.sectors.all { it.score in 0.0..100.0 }) { "Invalid score" }
            println("[SMOKE] PASS")
        }
        return
    }

    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "板块雷达 · Sector Radar",
            state = rememberWindowState(width = 540.dp, height = 920.dp)
        ) {
            val viewModel = remember { RadarViewModel(DesktopStore()) }
            RadarApp(viewModel)
        }
    }
}
