package com.zaneschepke.wireguardautotunnel.core.orchestration

import android.content.Intent
import com.zaneschepke.wireguardautotunnel.core.tunnel.VpnOffNotifier
import com.zaneschepke.wireguardautotunnel.domain.enums.NotificationAction
import com.zaneschepke.wireguardautotunnel.notification.NotificationService

class NotificationActionCoordinator(
    private val tunnelCoordinator: TunnelCoordinator,
    private val autoTunnelCoordinator: AutoTunnelCoordinator,
    private val vpnOffNotifier: VpnOffNotifier,
    private val pauseCoordinator: PauseCoordinator,
) {

    suspend fun handle(intent: Intent) {
        when (intent.action) {
            NotificationAction.AUTO_TUNNEL_OFF.name -> {
                autoTunnelCoordinator.disable()
            }

            NotificationAction.TUNNEL_OFF.name -> {

                val tunnelId = intent.getIntExtra(NotificationService.EXTRA_ID, STOP_ALL_TUNNELS_ID)

                if (tunnelId == STOP_ALL_TUNNELS_ID) {
                    tunnelCoordinator.stopActiveTunnels()
                    return
                }
                tunnelCoordinator.stopTunnel(tunnelId)
            }

            NotificationAction.STOP_ALL.name -> {
                tunnelCoordinator.stopActiveTunnels()
            }

            NotificationAction.REACTIVATE.name -> {
                vpnOffNotifier.reactivate()
            }

            NotificationAction.RESUME.name -> pauseCoordinator.resume()

            NotificationAction.PAUSE_ADD_5_MIN.name ->
                pauseCoordinator.extend(5 * PauseCoordinator.MINUTE_MS)

            NotificationAction.PAUSE_ADD_15_MIN.name ->
                pauseCoordinator.extend(15 * PauseCoordinator.MINUTE_MS)

            NotificationAction.PAUSE_INDEFINITE.name -> pauseCoordinator.makeIndefinite()

            PauseCoordinator.ACTION_PAUSE_WARN -> pauseCoordinator.onWarnDue()

            PauseCoordinator.ACTION_PAUSE_END -> pauseCoordinator.onEndDue()
        }
    }

    companion object {
        const val STOP_ALL_TUNNELS_ID = 0
    }
}
