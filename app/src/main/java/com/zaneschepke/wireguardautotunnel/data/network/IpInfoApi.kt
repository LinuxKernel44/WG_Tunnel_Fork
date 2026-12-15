package com.zaneschepke.wireguardautotunnel.data.network

/** What the outside world sees of this device's connection. */
data class PublicIpInfo(
    val ip: String,
    val country: String?,
    val isp: String?,
    val isTor: Boolean?,
    val latencyMs: Long?,
)

interface IpInfoApi {
    /** Looks up the public IP, its location and provider, and whether it is a Tor exit. */
    suspend fun fetch(): Result<PublicIpInfo>
}
