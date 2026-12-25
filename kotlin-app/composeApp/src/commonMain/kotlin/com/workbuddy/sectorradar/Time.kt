package com.workbuddy.sectorradar

import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.max
import kotlin.math.min

fun bjNow() = Clock.System.now().toLocalDateTime(TimeZone.of("Asia/Shanghai"))

fun bjClock(): String {
    val d = bjNow()
    return "${d.monthNumber.pad2()}-${d.dayOfMonth.pad2()} ${d.hour.pad2()}:${d.minute.pad2()}"
}

fun bjDateStr(): String {
    val d = bjNow()
    return "${d.year}-${d.monthNumber.pad2()}-${d.dayOfMonth.pad2()}"
}

fun Int.pad2() = toString().padStart(2, '0')

private fun nthSunday(year: Int, month: Int, n: Int): Int {
    val first = LocalDate(year, month, 1).dayOfWeek.value % 7 // Monday=1 ... Sunday=7 -> Sunday=0
    return 1 + ((7 - first) % 7) + (n - 1) * 7
}

private fun isUsDst(d: LocalDate): Boolean {
    if (d.monthNumber < 3 || d.monthNumber > 11) return false
    if (d.monthNumber == 3) return d.dayOfMonth >= nthSunday(d.year, 3, 2)
    if (d.monthNumber == 11) return d.dayOfMonth < nthSunday(d.year, 11, 1)
    return true
}

fun sessionOf(market: Market): Session {
    val d = bjNow()
    val dow = d.dayOfWeek.value % 7 // Sunday=0, Saturday=6
    val mins = d.hour * 60 + d.minute
    val weekend = dow == 0 || dow == 6
    if (market == Market.CN) {
        if (weekend) return Session(false, 1.0, "休市")
        val open = (mins in 570 until 690) || (mins in 780 until 900)
        val elapsed = when {
            mins < 570 -> 0
            mins < 690 -> mins - 570
            mins < 780 -> 120
            else -> min(240, 120 + mins - 780)
        }
        return Session(open, if (open) (elapsed / 240.0).coerceIn(0.08, 1.0) else 1.0, if (open) "交易中" else "休市")
    }
    if (market == Market.HK) {
        if (weekend) return Session(false, 1.0, "休市")
        val open = (mins in 570 until 720) || (mins in 780 until 960)
        val elapsed = when {
            mins < 570 -> 0
            mins < 720 -> mins - 570
            mins < 780 -> 150
            else -> min(330, 150 + mins - 780)
        }
        return Session(open, if (open) (elapsed / 330.0).coerceIn(0.08, 1.0) else 1.0, if (open) "交易中" else "休市")
    }
    val date = LocalDate(d.year, d.monthNumber, d.dayOfMonth)
    val dst = isUsDst(date)
    val start = if (dst) 1350 else 1290
    val end = if (dst) 300 else 240
    val friNight = dow == 6 && mins < end
    val weekdayNight = dow in 1..5 && mins >= start
    val afterMidnight = dow in 2..6 && mins < end
    val open = friNight || weekdayNight || afterMidnight
    val elapsed = when {
        weekdayNight -> min(390, mins - start)
        friNight || afterMidnight -> (if (dst) 120 else 150) + mins
        else -> 0
    }
    return Session(open, if (open) (elapsed / 390.0).coerceIn(0.08, 1.0) else 1.0, if (open) "交易中" else "休市")
}

fun anyMarketOpen() = Market.values().any { sessionOf(it).open }

@Suppress("UNUSED_PARAMETER")
private fun unusedMathKeep(a: Double, b: Double) = max(a, b)
