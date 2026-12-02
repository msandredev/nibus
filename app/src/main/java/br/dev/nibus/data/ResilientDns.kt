package br.dev.nibus.data

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Some VPNs (including Tailscale with an overridden DNS) fail to resolve
 * public hostnames. If the system resolver fails, fall back to DNS-over-HTTPS
 * through Cloudflare's IP, which does not need a working system DNS.
 */
object ResilientDns : Dns {
    private val dohClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    override fun lookup(hostname: String): List<InetAddress> {
        // DoH first: it works even when a VPN hijacks the system resolver,
        // and these hosts are public anyway. Fall back to the system resolver.
        return resolveViaDoh(hostname) ?: Dns.SYSTEM.lookup(hostname)
    }

    private fun resolveViaDoh(hostname: String): List<InetAddress>? = try {
        val url = "https://1.1.1.1/dns-query?name=${URLEncoder.encode(hostname, "UTF-8")}&type=A"
        val request = Request.Builder()
            .url(url)
            .header("accept", "application/dns-json")
            .build()
        dohClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            val answers = JSONObject(body).optJSONArray("Answer") ?: return null
            buildList {
                for (i in 0 until answers.length()) {
                    val answer = answers.optJSONObject(i) ?: continue
                    if (answer.optInt("type") == 1) {
                        val data = answer.optString("data")
                        if (data.isNotBlank()) add(InetAddress.getByName(data))
                    }
                }
            }.ifEmpty { null }
        }
    } catch (_: Exception) {
        null
    }
}
