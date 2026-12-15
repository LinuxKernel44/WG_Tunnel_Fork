package com.zaneschepke.wireguardautotunnel.ui.screens.dashboard

import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.zaneschepke.wireguardautotunnel.R
import com.zaneschepke.wireguardautotunnel.ui.LocalNavController
import com.zaneschepke.wireguardautotunnel.ui.common.functions.rememberClipboardHelper
import com.zaneschepke.wireguardautotunnel.ui.navigation.Route
import com.zaneschepke.wireguardautotunnel.ui.screens.pause.PauseDialogActivity
import com.zaneschepke.wireguardautotunnel.util.extensions.abbreviateKey
import com.zaneschepke.wireguardautotunnel.util.extensions.toAgoDisplay
import com.zaneschepke.wireguardautotunnel.util.extensions.toUptimeDisplay
import com.zaneschepke.wireguardautotunnel.viewmodel.DashboardTunnel
import com.zaneschepke.wireguardautotunnel.viewmodel.DashboardUiState
import com.zaneschepke.wireguardautotunnel.viewmodel.DashboardViewModel
import com.zaneschepke.wireguardautotunnel.viewmodel.IpState
import kotlinx.coroutines.awaitCancellation
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun DashboardScreen(viewModel: DashboardViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = LocalNavController.current
    val onDashboard = navController.currentRoute is Route.Dashboard

    // Sampling and network lookups run only while this tab is the visible route and the app is in
    // the foreground. Leaving either one cancels them, including a lookup still in flight.
    LaunchedEffect(onDashboard, lifecycleOwner) {
        if (!onDashboard) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.start()
            try {
                awaitCancellation()
            } finally {
                viewModel.stop()
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val tunnel = state.tunnel
        if (tunnel == null) {
            NoTunnelCard()
        } else {
            TunnelHeader(tunnel, state)
        }
        PublicIpCard(state, onRecheck = viewModel::recheckIp)
        if (tunnel != null) {
            ThroughputCard(state)
            StatsGrid(tunnel, state)
            QualityCard(state)
            DetailsCard(tunnel)
            ProtectionCard(tunnel, state)
            ActionsRow(onRestart = viewModel::restartTunnel, onStop = viewModel::stopTunnel)
        }
    }
}

@Composable
private fun DashboardCard(title: String?, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            title?.let {
                Text(
                    it.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, mono: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (mono) FontFamily.Monospace else null,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}

@Composable
private fun NoTunnelCard() {
    DashboardCard(title = null) {
        Text(
            stringResource(R.string.dashboard_no_tunnel),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(R.string.dashboard_no_tunnel_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TunnelHeader(tunnel: DashboardTunnel, state: DashboardUiState) {
    val context = LocalContext.current
    DashboardCard(title = null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(tunnel.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    tunnel.state.asLocalizedString(context),
                    style = MaterialTheme.typography.bodyMedium,
                    color = tunnel.state.asColor(),
                )
            }
            Text(
                stringResource(R.string.dashboard_live),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun PublicIpCard(state: DashboardUiState, onRecheck: () -> Unit) {
    val clipboard = rememberClipboardHelper()
    DashboardCard(title = stringResource(R.string.dashboard_public_ip)) {
        when (val ip = state.ip) {
            IpState.Loading ->
                Text(
                    stringResource(R.string.dashboard_ip_loading),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            IpState.Failed ->
                Text(
                    stringResource(R.string.dashboard_ip_failed),
                    color = MaterialTheme.colorScheme.error,
                )
            is IpState.Loaded -> {
                Text(
                    ip.info.ip,
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary,
                )
                val place = listOfNotNull(ip.info.country, ip.info.isp).joinToString(" · ")
                if (place.isNotEmpty()) {
                    InfoRow(stringResource(R.string.dashboard_location), place)
                }
                InfoRow(
                    stringResource(R.string.dashboard_last_ip_change),
                    ip.changedAtMs?.toAgoText(state.nowMs)
                        ?: stringResource(R.string.dashboard_no_ip_change),
                )
                InfoRow(
                    stringResource(R.string.dashboard_tor),
                    stringResource(
                        when (ip.info.isTor) {
                            true -> R.string.dashboard_tor_yes
                            false -> R.string.dashboard_tor_no
                            null -> R.string.dashboard_tor_unknown
                        },
                    ),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { clipboard.copy(ip.info.ip) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.dashboard_copy_ip))
                    }
                    Button(onClick = onRecheck, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.dashboard_recheck_ip))
                    }
                }
            }
        }
    }
}

private fun Long.toAgoText(now: Long): String = (this / 1000).toAgoDisplay(now) ?: ""

@Composable
private fun ThroughputCard(state: DashboardUiState) {
    val context = LocalContext.current
    val dlColor = MaterialTheme.colorScheme.primary
    val ulColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    DashboardCard(title = stringResource(R.string.dashboard_throughput)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            SpeedColumn(
                stringResource(R.string.dashboard_download),
                speed(context, state.dlBytesPerSec),
                dlColor,
                Modifier.weight(1f),
            )
            SpeedColumn(
                stringResource(R.string.dashboard_upload),
                speed(context, state.ulBytesPerSec),
                ulColor,
                Modifier.weight(1f),
            )
        }
        Canvas(modifier = Modifier.fillMaxWidth().height(96.dp)) {
            for (i in 1..3) {
                val y = size.height * i / 4
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }
            drawSeries(state.dlHistory, dlColor, null)
            drawSeries(state.ulHistory, ulColor, PathEffect.dashPathEffect(floatArrayOf(14f, 8f)))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                stringResource(R.string.dashboard_last_60s),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(
                    R.string.dashboard_peak_template,
                    speed(context, state.dlPeak),
                    speed(context, state.ulPeak),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun speed(context: android.content.Context, bytesPerSec: Double): String =
    context.getString(
        R.string.dashboard_speed_template,
        Formatter.formatFileSize(context, bytesPerSec.toLong()),
    )

@Composable
private fun SpeedColumn(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = color)
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}

private fun DrawScope.drawSeries(values: List<Double>, color: Color, effect: PathEffect?) {
    if (values.size < 2) return
    val max = maxOf(values.max(), 1.0)
    val step = size.width / (HISTORY_POINTS - 1)
    val startX = size.width - step * (values.size - 1)
    val path = Path()
    values.forEachIndexed { i, v ->
        val x = startX + step * i
        val y = size.height - (v / max).toFloat() * (size.height - 6f) - 3f
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(
        path,
        color,
        style =
            Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect),
    )
}

private const val HISTORY_POINTS = 60

@Composable
private fun StatsGrid(tunnel: DashboardTunnel, state: DashboardUiState) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(
                stringResource(R.string.dashboard_received),
                Formatter.formatFileSize(context, tunnel.rxBytes),
                Modifier.weight(1f),
            )
            StatTile(
                stringResource(R.string.dashboard_sent),
                Formatter.formatFileSize(context, tunnel.txBytes),
                Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile(
                stringResource(R.string.dashboard_uptime),
                tunnel.startedAtMs?.toUptimeDisplay(state.nowMs) ?: "–",
                Modifier.weight(1f),
            )
            StatTile(
                stringResource(R.string.dashboard_handshake),
                tunnel.lastHandshakeSeconds.toAgoDisplay(state.nowMs)
                    ?: stringResource(R.string.never),
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(PaddingValues(16.dp, 14.dp))) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun QualityCard(state: DashboardUiState) {
    DashboardCard(title = stringResource(R.string.dashboard_quality)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            SpeedColumn(
                stringResource(R.string.dashboard_latency),
                state.latencyMs?.let { "$it ms" } ?: "–",
                MaterialTheme.colorScheme.onSurface,
                Modifier.weight(1f),
            )
            SpeedColumn(
                stringResource(R.string.dashboard_jitter),
                state.jitterMs?.let { "$it ms" } ?: "–",
                MaterialTheme.colorScheme.onSurface,
                Modifier.weight(1f),
            )
        }
        Text(
            stringResource(R.string.dashboard_latency_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DetailsCard(tunnel: DashboardTunnel) {
    DashboardCard(title = stringResource(R.string.dashboard_details)) {
        tunnel.endpoint?.let {
            InfoRow(stringResource(R.string.dashboard_endpoint), it, mono = true)
        }
        tunnel.address?.let {
            InfoRow(stringResource(R.string.dashboard_interface), it, mono = true)
        }
        tunnel.dns?.let { InfoRow(stringResource(R.string.dashboard_dns), it, mono = true) }
        tunnel.mtu?.let { InfoRow(stringResource(R.string.dashboard_mtu), it.toString()) }
        tunnel.peerKey?.let {
            InfoRow(stringResource(R.string.dashboard_peer), it.abbreviateKey(), mono = true)
        }
        InfoRow(stringResource(R.string.dashboard_mode), tunnel.mode)
    }
}

@Composable
private fun ProtectionCard(tunnel: DashboardTunnel, state: DashboardUiState) {
    DashboardCard(title = stringResource(R.string.dashboard_protection)) {
        InfoRow(stringResource(R.string.dashboard_recoveries), tunnel.recoveries.toString())
        InfoRow(
            stringResource(R.string.dashboard_auto_tunnel),
            stringResource(
                if (state.autoTunnelActive) R.string.dashboard_on else R.string.dashboard_off,
            ),
        )
    }
}

@Composable
private fun ActionsRow(onRestart: () -> Unit, onStop: () -> Unit) {
    val context = LocalContext.current
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(
            onClick = {
                context.startActivity(PauseDialogActivity.intent(context, ownTask = false))
            },
            modifier = Modifier.weight(1f),
        ) {
            Text(stringResource(R.string.pause))
        }
        OutlinedButton(onClick = onRestart, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.dashboard_restart))
        }
        OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.stop))
        }
    }
}
