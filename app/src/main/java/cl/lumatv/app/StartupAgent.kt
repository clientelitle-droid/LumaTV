package cl.lumatv.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class StartupCheck(val internetReachable: Boolean, val dnsEndpointReachable: Boolean)

object StartupAgent {
    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .callTimeout(4, TimeUnit.SECONDS)
        .build()

    suspend fun runOnce(): StartupCheck = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://cloudflare-dns.com/dns-query?name=example.com&type=A")
            .header("accept", "application/dns-json")
            .build()
        val reachable = runCatching {
            client.newCall(request).execute().use { it.isSuccessful }
        }.getOrDefault(false)
        StartupCheck(internetReachable = reachable, dnsEndpointReachable = reachable)
    }
}
