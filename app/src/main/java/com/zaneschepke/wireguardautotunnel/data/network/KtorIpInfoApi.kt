package com.zaneschepke.wireguardautotunnel.data.network

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class IpWhoIsResponse(
    val success: Boolean = true,
    val ip: String? = null,
    val country: String? = null,
    val connection: Connection? = null,
) {
    @Serializable data class Connection(val isp: String? = null, val org: String? = null)
}

@Serializable
private data class TorCheckResponse(
    @SerialName("IsTor") val isTor: Boolean = false,
    @SerialName("IP") val ip: String? = null,
)

/**
 * Both services are asked over the active network, so through the tunnel when one is up. The Tor
 * check is best effort and never fails the lookup.
 */
class KtorIpInfoApi(private val client: HttpClient) : IpInfoApi {

    override suspend fun fetch(): Result<PublicIpInfo> = coroutineScope {
        val tor = async { runCatching { torCheck() }.getOrNull() }
        val info = runCatching {
            val start = System.nanoTime()
            val response: IpWhoIsResponse =
                client.get(IP_URL) { timeout { requestTimeoutMillis = TIMEOUT_MS } }.body()
            val latency = (System.nanoTime() - start) / 1_000_000
            val ip = response.ip?.takeIf { response.success } ?: error("IP lookup failed")
            PublicIpInfo(
                ip = ip,
                country = response.country,
                isp = response.connection?.isp ?: response.connection?.org,
                isTor = null,
                latencyMs = latency,
            )
        }
        val torResult = tor.await()
        info.map { it.copy(isTor = torResult?.isTor) }
    }

    private suspend fun torCheck(): TorCheckResponse =
        client.get(TOR_URL) { timeout { requestTimeoutMillis = TIMEOUT_MS } }.body()

    private companion object {
        const val IP_URL = "https://ipwho.is/"
        const val TOR_URL = "https://check.torproject.org/api/ip"
        const val TIMEOUT_MS = 10_000L
    }
}
