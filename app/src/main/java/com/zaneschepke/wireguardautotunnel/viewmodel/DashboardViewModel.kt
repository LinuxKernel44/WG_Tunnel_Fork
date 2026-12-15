package com.zaneschepke.wireguardautotunnel.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import com.wgtunnel.backend.model.BackendMode
import com.wgtunnel.backend.state.ActiveTunnel
import com.zaneschepke.wireguardautotunnel.core.orchestration.TunnelCoordinator
import com.zaneschepke.wireguardautotunnel.core.tunnel.Ipv6Blocker
import com.zaneschepke.wireguardautotunnel.data.network.IpInfoApi
import com.zaneschepke.wireguardautotunnel.data.network.PublicIpInfo
import com.zaneschepke.wireguardautotunnel.domain.repository.TunnelRepository
import com.zaneschepke.wireguardautotunnel.service.autotunnel.AutoTunnelStateHolder
import com.zaneschepke.wireguardautotunnel.ui.state.DisplayTunnelState
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the dashboard shows about the running tunnel. Null fields mean "not known". */
data class DashboardTunnel(
    val id: Int,
    val name: String,
    val state: DisplayTunnelState,
    val startedAtMs: Long?,
    val mode: String,
    val rxBytes: Long,
    val txBytes: Long,
    val lastHandshakeSeconds: Long?,
    val endpoint: String?,
    val address: String?,
    val dns: String?,
    val mtu: Int?,
    val peerKey: String?,
    val recoveries: Int,
)

sealed interface IpState {
    data object Loading : IpState

    data class Loaded(val info: PublicIpInfo, val changedAtMs: Long?) : IpState

    data object Failed : IpState
}

data class DashboardUiState(
    val nowMs: Long = System.currentTimeMillis(),
    val tunnel: DashboardTunnel? = null,
    val dlBytesPerSec: Double = 0.0,
    val ulBytesPerSec: Double = 0.0,
    val dlHistory: List<Double> = emptyList(),
    val ulHistory: List<Double> = emptyList(),
    val dlPeak: Double = 0.0,
    val ulPeak: Double = 0.0,
    val latencyMs: Long? = null,
    val jitterMs: Long? = null,
    val latencyHistory: List<Long> = emptyList(),
    val ip: IpState = IpState.Loading,
    val autoTunnelActive: Boolean = false,
)

private val log = Logger.withTag("DashboardViewModel")

class DashboardViewModel(
    private val tunnelCoordinator: TunnelCoordinator,
    private val tunnelRepository: TunnelRepository,
    private val ipInfoApi: IpInfoApi,
    private val autoTunnelStateHolder: AutoTunnelStateHolder,
) : ViewModel() {

    private val _state = MutableStateFlow(DashboardUiState())
    val state: StateFlow<DashboardUiState> = _state.asStateFlow()

    private var samplerJob: Job? = null
    private var ipJob: Job? = null
    private var lastTotals: Triple<Int, Long, Long>? = null
    private var lastSampleMs = 0L
    private var lastTunnelId: Int? = null

    /** Starts live updates, called while the screen is visible. */
    fun start() {
        if (samplerJob?.isActive != true) log.d { "Dashboard updates started" }
        if (samplerJob?.isActive != true) {
            samplerJob = viewModelScope.launch {
                while (true) {
                    sample()
                    delay(SAMPLE_MS)
                }
            }
        }
        if (ipJob?.isActive != true) {
            ipJob = viewModelScope.launch {
                while (true) {
                    refreshIp()
                    delay(IP_REFRESH_MS)
                }
            }
        }
    }

    override fun onCleared() {
        stop()
    }

    fun stop() {
        if (samplerJob != null || ipJob != null) log.d { "Dashboard updates stopped" }
        samplerJob?.cancel()
        samplerJob = null
        // History from before a pause would show as one long, misleading average
        lastTotals = null
        _state.update { it.copy(dlHistory = emptyList(), ulHistory = emptyList()) }
        ipJob?.cancel()
        ipJob = null
    }

    fun recheckIp() {
        ipJob?.cancel()
        ipJob = null
        start()
    }

    fun restartTunnel() {
        viewModelScope.launch { tunnelCoordinator.restartActiveTunnels() }
    }

    fun stopTunnel() {
        viewModelScope.launch { tunnelCoordinator.stopActiveTunnels() }
    }

    private suspend fun sample() {
        val now = System.currentTimeMillis()
        val active = tunnelCoordinator.backendStatus.value.activeTunnels.entries.firstOrNull()
        val tunnel = active?.let { (id, tunnel) ->
            val name = tunnelRepository.getById(id)?.name ?: id.toString()
            tunnel.toDashboard(id, name)
        }

        // A tunnel change, or counters that went backwards, starts the speed history over
        var dl = 0.0
        var ul = 0.0
        var reset = tunnel == null || tunnel.id != lastTunnelId
        if (tunnel != null) {
            val previous = lastTotals
            if (previous != null && previous.first == tunnel.id && now > lastSampleMs) {
                val seconds = (now - lastSampleMs) / 1000.0
                val dRx = tunnel.rxBytes - previous.second
                val dTx = tunnel.txBytes - previous.third
                if (dRx < 0 || dTx < 0) {
                    reset = true
                } else {
                    dl = dRx / seconds
                    ul = dTx / seconds
                }
            }
            lastTotals = Triple(tunnel.id, tunnel.rxBytes, tunnel.txBytes)
        } else {
            lastTotals = null
        }
        lastSampleMs = now
        lastTunnelId = tunnel?.id

        _state.update { s ->
            val dlHistory = if (reset) emptyList() else (s.dlHistory + dl).takeLast(HISTORY)
            val ulHistory = if (reset) emptyList() else (s.ulHistory + ul).takeLast(HISTORY)
            s.copy(
                nowMs = now,
                tunnel = tunnel,
                dlBytesPerSec = dl,
                ulBytesPerSec = ul,
                dlHistory = dlHistory,
                ulHistory = ulHistory,
                dlPeak = if (reset) 0.0 else maxOf(s.dlPeak, dl),
                ulPeak = if (reset) 0.0 else maxOf(s.ulPeak, ul),
                autoTunnelActive = autoTunnelStateHolder.active.value,
            )
        }
    }

    private suspend fun refreshIp() {
        ipInfoApi
            .fetch()
            .onSuccess { info ->
                _state.update { s ->
                    val previous = (s.ip as? IpState.Loaded)
                    val changedAt =
                        when {
                            previous == null -> null
                            previous.info.ip != info.ip -> System.currentTimeMillis()
                            else -> previous.changedAtMs
                        }
                    val rtt = info.latencyMs
                    val history =
                        if (rtt != null) (s.latencyHistory + rtt).takeLast(HISTORY)
                        else s.latencyHistory
                    val jitter =
                        if (history.size >= 2) abs(history.last() - history[history.size - 2])
                        else null
                    s.copy(
                        ip = IpState.Loaded(info, changedAt),
                        latencyMs = rtt,
                        jitterMs = jitter,
                        latencyHistory = history,
                    )
                }
            }
            .onFailure {
                _state.update { s ->
                    if (s.ip is IpState.Loaded) s else s.copy(ip = IpState.Failed)
                }
            }
    }

    private fun ActiveTunnel.toDashboard(id: Int, name: String): DashboardTunnel {
        val config = activeConfig
        val peers = config?.peers.orEmpty().filterNot(Ipv6Blocker::isBlocker)
        val peer = peers.firstOrNull()
        val iface = config?.interfaceSection
        return DashboardTunnel(
            id = id,
            name = name,
            state = DisplayTunnelState.from(this),
            startedAtMs = uptime,
            mode =
                when (mode) {
                    is BackendMode.Vpn -> "VPN"
                    is BackendMode.Proxy.KillSwitchPrimary -> "Lockdown"
                    is BackendMode.Proxy -> "Proxy"
                    else -> "VPN"
                },
            rxBytes = peers.sumOf { it.rxBytes ?: 0L },
            txBytes = peers.sumOf { it.txBytes ?: 0L },
            lastHandshakeSeconds = peer?.lastHandshakeSeconds,
            endpoint = peer?.endpoint,
            address = iface?.address,
            dns = iface?.dns,
            mtu = iface?.mtu,
            peerKey = peer?.publicKey,
            recoveries = recoveryAttempts,
        )
    }

    private companion object {
        const val SAMPLE_MS = 1_000L
        const val IP_REFRESH_MS = 30_000L
        const val HISTORY = 60
    }
}
