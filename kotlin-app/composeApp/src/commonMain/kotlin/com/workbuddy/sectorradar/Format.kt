package com.workbuddy.sectorradar

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.round

fun Double.fixed(digits: Int = 2): String {
    if (!isFinite()) return "0"
    val factor = 10.0.pow(digits)
    val value = round(this * factor) / factor
    val raw = value.toString()
    if (raw.contains('E') || raw.contains('e')) return this.toString()
    val dot = raw.indexOf('.')
    if (digits == 0) return raw.substringBefore('.')
    if (dot < 0) return raw + "." + "0".repeat(digits)
    val decimals = raw.length - dot - 1
    return when {
        decimals == digits -> raw
        decimals > digits -> raw.substring(0, dot + 1 + digits)
        else -> raw + "0".repeat(digits - decimals)
    }
}

fun fmtPct(v: Double) = (if (v > 0) "+" else "") + v.fixed(2) + "%"

fun fmtMoney(v: Double): String {
    val a = abs(v)
    return when {
        a >= 1e8 -> (v / 1e8).fixed(2) + "亿"
        a >= 1e4 -> (v / 1e4).fixed(1) + "万"
        else -> a.fixed(0)
    }
}

fun median(values: List<Double>): Double {
    if (values.isEmpty()) return 0.0
    val s = values.sorted()
    val m = s.size / 2
    return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2.0
}
