package com.workbuddy.sectorradar

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.Duration

actual object PlatformHttp {
    private val client: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(6))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()

    actual fun get(url: String, timeoutMillis: Int): String {
        val request = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofMillis(timeoutMillis.toLong()))
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .header("Referer", "https://quote.eastmoney.com/")
            .GET()
            .build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString(Charsets.UTF_8))
        if (response.statusCode() !in 200..299) throw IllegalStateException("HTTP ${response.statusCode()}")
        return response.body()
    }
}

actual val PLATFORM_NAME: String = "Windows Desktop"

class DesktopStore : KeyValueStore {
    private val file: Path = Paths.get(System.getProperty("user.home"), ".sector-radar", "settings.json")
    override fun read(): String? = try {
        if (Files.exists(file)) String(Files.readAllBytes(file), Charsets.UTF_8) else null
    } catch (_: Exception) {
        null
    }

    override fun write(value: String) {
        try {
            Files.createDirectories(file.parent)
            Files.write(file, value.toByteArray(Charsets.UTF_8))
        } catch (_: Exception) {
            // A read-only profile must not break market scanning.
        }
    }
}
