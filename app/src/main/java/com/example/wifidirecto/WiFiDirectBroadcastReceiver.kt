package com.example.wifidirecto

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.NetworkInfo
import android.net.wifi.p2p.WifiP2pManager
import android.widget.Toast
import androidx.annotation.RequiresPermission

class WiFiDirectBroadcastReceiver(
    private val manager: WifiP2pManager?,
    private val channel: WifiP2pManager.Channel?,
    private val activity: MainActivity
) : BroadcastReceiver() {

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.NEARBY_WIFI_DEVICES])
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            // 1. Verifica si el Wi-Fi P2P está encendido o apagado
            WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                val isEnabled = state == WifiP2pManager.WIFI_P2P_STATE_ENABLED

                // Avisamos a la actividad para que actualice la UI
                activity.onWifiDirectStateChanged(isEnabled)
            }

            // 2. Avisa cuando la lista de dispositivos disponibles cambió
            WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                manager?.requestPeers(channel, activity.peerListListener)
            }

            // 3. Avisa cuando el estado de la conexión cambió
            WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                manager?.let {
                    // Obtenemos la información de red del intent
                    val networkInfo = intent.getParcelableExtra<NetworkInfo>(WifiP2pManager.EXTRA_NETWORK_INFO)

                    if (networkInfo?.isConnected == true) {
                        // Si estamos conectados, pedimos los detalles (IPs, quién es el dueño, etc.)
                        it.requestConnectionInfo(channel, activity.connectionListener)
                    }
                }
            }

            // 4. Avisa cuando cambian los detalles de este dispositivo
            WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION -> {
                // Aquí podrías actualizar el nombre de "Tu dispositivo" en la pantalla si quisieras
            }
        }
    }
}