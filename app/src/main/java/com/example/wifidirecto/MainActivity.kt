package com.example.wifidirecto

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.wifidirecto.ui.theme.WifiDirectoTheme

class MainActivity : ComponentActivity() {

    private lateinit var manager: WifiP2pManager
    private lateinit var channel: WifiP2pManager.Channel
    private var receiver: BroadcastReceiver? = null // Cambiado a opcional
    private val intentFilter = IntentFilter()

    val peers = mutableStateListOf<WifiP2pDevice>()

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.entries.all { it.value }
        if (!allGranted) {
            Toast.makeText(this, "Se requieren permisos para escanear", Toast.LENGTH_LONG).show()
        }
    }

    val peerListListener = WifiP2pManager.PeerListListener { peerList ->
        val refreshedPeers = peerList.deviceList
        if (refreshedPeers.toSet() != peers.toSet()) {
            peers.clear()
            peers.addAll(refreshedPeers)
        }
    }

    val connectionListener = WifiP2pManager.ConnectionInfoListener { info ->
        if (info.groupFormed && info.isGroupOwner) {
            Toast.makeText(this, "Dueño del Grupo (Server): ${info.groupOwnerAddress?.hostAddress}", Toast.LENGTH_LONG).show()
        } else if (info.groupFormed) {
            Toast.makeText(this, "Conectado como Cliente", Toast.LENGTH_SHORT).show()
        }
    }

    // --- FUNCIÓN QUE FALTABA ---
    fun onWifiDirectStateChanged(isEnabled: Boolean) {
        if (!isEnabled) {
            Toast.makeText(this, "Wi-Fi Direct desactivado. Actívalo.", Toast.LENGTH_SHORT).show()
            peers.clear()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        pedirPermisos()

        intentFilter.apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        }

        manager = getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
        channel = manager.initialize(this, mainLooper, null)

        setContent {
            WifiDirectoTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Column(modifier = Modifier.padding(innerPadding).padding(16.dp)) {
                        Text(text = "P2P Wi-Fi Direct", style = MaterialTheme.typography.headlineMedium)

                        Button(
                            onClick = { descubrirPeers() },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                        ) {
                            Text("Buscar Dispositivos")
                        }

                        Text(text = "Dispositivos encontrados: ${peers.size}")

                        LazyColumn {
                            items(peers) { device ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clickable { conectarConPeer(device) },
                                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text(text = device.deviceName.ifEmpty { "Desconocido" }, style = MaterialTheme.typography.titleMedium)
                                        Text(text = device.deviceAddress, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun pedirPermisos() {
        val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
        requestPermissionLauncher.launch(permissions.toTypedArray())
    }

    private fun descubrirPeers() {
        // Validación extra de seguridad
        try {
            manager.discoverPeers(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { Toast.makeText(this@MainActivity, "Buscando...", Toast.LENGTH_SHORT).show() }
                override fun onFailure(reason: Int) { Toast.makeText(this@MainActivity, "Error: $reason", Toast.LENGTH_SHORT).show() }
            })
        } catch (e: SecurityException) {
            Toast.makeText(this, "Faltan permisos de ubicación", Toast.LENGTH_SHORT).show()
        }
    }

    private fun conectarConPeer(device: WifiP2pDevice) {
        val config = WifiP2pConfig().apply {
            deviceAddress = device.deviceAddress
            wps.setup = WpsInfo.PBC
        }

        try {
            manager.connect(channel, config, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    Toast.makeText(this@MainActivity, "Iniciando conexión...", Toast.LENGTH_SHORT).show()
                }
                override fun onFailure(reason: Int) {
                    Toast.makeText(this@MainActivity, "Error al conectar: $reason", Toast.LENGTH_SHORT).show()
                }
            })
        } catch (e: SecurityException) {
            Log.e("P2P", "Error de seguridad al conectar", e)
        }
    }

    override fun onResume() {
        super.onResume()
        receiver = WiFiDirectBroadcastReceiver(manager, channel, this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, intentFilter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(receiver, intentFilter)
        }
    }

    override fun onPause() {
        super.onPause()
        receiver?.let { unregisterReceiver(it) }
    }
}