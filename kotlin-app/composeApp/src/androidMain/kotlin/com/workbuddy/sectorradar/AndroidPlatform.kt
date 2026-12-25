package com.workbuddy.sectorradar

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

actual object PlatformHttp {
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    actual fun get(url: String, timeoutMillis: Int): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .header("Referer", "https://quote.eastmoney.com/")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            return response.body?.string() ?: throw IllegalStateException("空响应")
        }
    }
}

actual val PLATFORM_NAME: String = "Android"

class AndroidStore(context: Context) : KeyValueStore {
    private val prefs = context.applicationContext.getSharedPreferences("sector_radar", Context.MODE_PRIVATE)
    override fun read(): String? = prefs.getString("data", null)
    override fun write(value: String) {
        prefs.edit().putString("data", value).apply()
    }
}
