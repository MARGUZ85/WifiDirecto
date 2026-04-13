package com.example.wifidirecto

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import com.example.wifidirecto.ui.theme.WifiDirectoTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

class MainActivity : ComponentActivity() {

    private lateinit var manager: WifiP2pManager
    private lateinit var channel: WifiP2pManager.Channel
    private var receiver: BroadcastReceiver? = null
    private val intentFilter = IntentFilter()

    // Estados de la UI
    val peers = mutableStateListOf<WifiP2pDevice>()
    var mensajeRecibido by mutableStateOf("Esperando datos...")
    var mensajeAEnviar by mutableStateOf("")

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions.entries.all { it.value }) {
            Toast.makeText(this, "Permisos concedidos", Toast.LENGTH_SHORT).show()
        }
    }

    // Listener para descubrir dispositivos
    val peerListListener = WifiP2pManager.PeerListListener { peerList ->
        val refreshedPeers = peerList.deviceList
        if (refreshedPeers.toSet() != peers.toSet()) {
            peers.clear()
            peers.addAll(refreshedPeers)
        }
    }

    // Listener para la conexión exitosa
    val connectionListener = WifiP2pManager.ConnectionInfoListener { info ->
        if (info.groupFormed && info.isGroupOwner) {
            mensajeRecibido = "Eres el DUEÑO (Servidor). Esperando cliente..."
            iniciarServidor()
        } else if (info.groupFormed) {
            mensajeRecibido = "Eres CLIENTE. IP del dueño: ${info.groupOwnerAddress?.hostAddress}"
            // Guardamos la IP para usarla al presionar "Enviar"
            this.hostAddress = info.groupOwnerAddress?.hostAddress
        }
    }

    private var hostAddress: String? = null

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
                        Text("Wi-Fi Direct P2P", style = MaterialTheme.typography.headlineMedium)

                        Spacer(modifier = Modifier.height(8.dp))

                        // Panel de Mensajes
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                            Column(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
                                Text("Estado/Mensaje:", style = MaterialTheme.typography.labelSmall)
                                Text(mensajeRecibido, style = MaterialTheme.typography.bodyLarge)
                            }
                        }

                        TextField(
                            value = mensajeAEnviar,
                            onValueChange = { mensajeAEnviar = it },
                            label = { Text("Escribe un mensaje") },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { descubrirPeers() }, modifier = Modifier.weight(1f)) {
                                Text("Buscar")
                            }
                            Button(
                                onClick = { hostAddress?.let { enviarMensaje(it, mensajeAEnviar) } },
                                modifier = Modifier.weight(1f),
                                enabled = hostAddress != null
                            ) {
                                Text("Enviar")
                            }
                        }

                        Text("Dispositivos cercanos: ${peers.size}", modifier = Modifier.padding(top = 16.dp))

                        LazyColumn {
                            items(peers) { device ->
                                Card(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                        .clickable { conectarConPeer(device) }
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text(device.deviceName.ifEmpty { "Desconocido" })
                                        Text(device.deviceAddress, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // --- LÓGICA DE RED (SOCKETS) ---

    private fun iniciarServidor() {
        GlobalScope.launch(Dispatchers.IO) {
            try {
                val serverSocket = ServerSocket(8888)
                while (true) {
                    val client = serverSocket.accept()
                    val input = client.getInputStream()
                    val buffer = ByteArray(1024)
                    val bytesRead = input.read(buffer)
                    val texto = String(buffer, 0, bytesRead)

                    withContext(Dispatchers.Main) {
                        mensajeRecibido = "Recibido: $texto"
                    }
                    client.close()
                }
            } catch (e: Exception) {
                Log.e("P2P", "Error servidor", e)
            }
        }
    }

    private fun enviarMensaje(host: String, msj: String) {
        GlobalScope.launch(Dispatchers.IO) {
            try {
                val socket = Socket()
                socket.connect(InetSocketAddress(host, 8888), 5000)
                val output: OutputStream = socket.getOutputStream()
                output.write(msj.toByteArray())
                output.close()
                socket.close()
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Enviado con éxito", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Log.e("P2P", "Error al enviar", e)
            }
        }
    }

    // --- MÉTODOS DE CONTROL ---

    private fun pedirPermisos() {
        val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
        requestPermissionLauncher.launch(permissions.toTypedArray())
    }

    private fun descubrirPeers() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        manager.discoverPeers(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() { Toast.makeText(this@MainActivity, "Buscando...", Toast.LENGTH_SHORT).show() }
            override fun onFailure(reason: Int) { Log.e("P2P", "Error discover: $reason") }
        })
    }

    private fun conectarConPeer(device: WifiP2pDevice) {
        val config = WifiP2pConfig().apply {
            deviceAddress = device.deviceAddress
            wps.setup = WpsInfo.PBC
        }
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        manager.connect(channel, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() { Toast.makeText(this@MainActivity, "Conectando...", Toast.LENGTH_SHORT).show() }
            override fun onFailure(reason: Int) { Toast.makeText(this@MainActivity, "Fallo conexión", Toast.LENGTH_SHORT).show() }
        })
    }

    fun onWifiDirectStateChanged(isEnabled: Boolean) {
        if (!isEnabled) {
            Toast.makeText(this, "Activa el Wi-Fi", Toast.LENGTH_SHORT).show()
            peers.clear()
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