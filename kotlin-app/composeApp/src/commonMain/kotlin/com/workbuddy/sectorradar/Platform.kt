package com.workbuddy.sectorradar

expect object PlatformHttp {
    fun get(url: String, timeoutMillis: Int = 10000): String
}

expect val PLATFORM_NAME: String

interface KeyValueStore {
    fun read(): String?
    fun write(value: String)
}
