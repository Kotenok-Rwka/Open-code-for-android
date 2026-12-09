package com.pocketcode

import okhttp3.OkHttpClient

/**
 * Общий HTTP-клиент: один пул соединений и диспетчер на процесс.
 * Новые клиенты на каждый вызов не переиспользуют сокеты и плодят потоки;
 * таймауты под конкретный запрос задаются через [client].newBuilder().
 */
object Net {
    val client: OkHttpClient = OkHttpClient()
}
