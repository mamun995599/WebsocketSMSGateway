package com.websocketsmsgateway

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.websocketsmsgateway.adapter.ConnectedDevicesAdapter
import com.websocketsmsgateway.adapter.WebSocketLogAdapter
import com.websocketsmsgateway.databinding.ActivityMainBinding
import com.websocketsmsgateway.model.ConnectedDevice
import com.websocketsmsgateway.model.WebSocketLog
import com.websocketsmsgateway.server.SmsWebSocketServer
import com.websocketsmsgateway.util.NetworkUtils
import com.websocketsmsgateway.util.PreferenceManager
import com.websocketsmsgateway.util.SmsHelper

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PreferenceManager
    private lateinit var smsHelper: SmsHelper

    private lateinit var devicesAdapter: ConnectedDevicesAdapter
    private lateinit var logsAdapter: WebSocketLogAdapter

    private val logEntries = mutableListOf<WebSocketLog>()
    private val connectedDevices = mutableListOf<ConnectedDevice>()

    private var gatewayService: SmsGatewayService? = null
    private var serviceBound = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as SmsGatewayService.LocalBinder
            gatewayService = binder.getService()
            serviceBound = true
            updateUI()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            gatewayService = null
            serviceBound = false
        }
    }

    private val broadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                SmsWebSocketServer.ACTION_DEVICES_UPDATE -> {
                    updateConnectedDevices()
                }
                SmsWebSocketServer.ACTION_LOG_UPDATE -> {
                    val typeStr = intent.getStringExtra("type") ?: "INFO"
                    val logType = try {
                        WebSocketLog.LogType.valueOf(typeStr)
                    } catch (e: Exception) {
                        WebSocketLog.LogType.INFO
                    }

                    val log = WebSocketLog(
                        timestamp = intent.getLongExtra("timestamp", System.currentTimeMillis()),
                        type = logType,
                        clientIp = intent.getStringExtra("clientIp") ?: "",
                        message = intent.getStringExtra("message") ?: ""
                    )
                    addLogEntry(log)
                }
            }
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.all { it.value }
        if (allGranted) {
            checkBatteryOptimization()
            updateSimInfo()
        } else {
            Toast.makeText(this, "Some permissions were denied", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PreferenceManager(this)
        smsHelper = SmsHelper(this)

        setupRecyclerViews()
        setupListeners()
        requestPermissions()

        if (prefs.webSocketPort != PreferenceManager.DEFAULT_WS_PORT) {
            binding.etWebSocketPort.setText(prefs.webSocketPort.toString())
        }

        binding.switchServer.isChecked = prefs.serverEnabled
    }

    override fun onStart() {
        super.onStart()
        bindToService()
        registerReceivers()
        updateIpAddresses()
        updateSimInfo()
    }

    override fun onStop() {
        super.onStop()
        unbindFromService()
        unregisterReceivers()
    }

    private fun setupRecyclerViews() {
        devicesAdapter = ConnectedDevicesAdapter()
        binding.rvConnectedDevices.layoutManager = LinearLayoutManager(this)
        binding.rvConnectedDevices.adapter = devicesAdapter

        logsAdapter = WebSocketLogAdapter()
        val logsLayoutManager = LinearLayoutManager(this)
        logsLayoutManager.stackFromEnd = true
        binding.rvConsoleLogs.layoutManager = logsLayoutManager
        binding.rvConsoleLogs.adapter = logsAdapter
    }

    private fun setupListeners() {
        binding.switchServer.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                startServer()
            } else {
                stopServer()
            }
        }

        binding.btnClearLogs.setOnClickListener {
            logEntries.clear()
            logsAdapter.submitList(mutableListOf())
        }
    }

    private fun startServer() {
        val wsPortText = binding.etWebSocketPort.text.toString()

        val wsPort: Int = if (wsPortText.isEmpty()) {
            PreferenceManager.DEFAULT_WS_PORT
        } else {
            wsPortText.toIntOrNull() ?: PreferenceManager.DEFAULT_WS_PORT
        }

        if (wsPort < 1024 || wsPort > 65535) {
            Toast.makeText(this, "Port must be between 1024 and 65535", Toast.LENGTH_SHORT).show()
            binding.switchServer.isChecked = false
            return
        }

        prefs.webSocketPort = wsPort
        prefs.serverEnabled = true

        SmsGatewayService.start(this, wsPort)

        binding.tvServerStatus.text = getString(R.string.server_running)
        binding.tvServerStatus.setTextColor(ContextCompat.getColor(this, R.color.success))

        binding.etWebSocketPort.isEnabled = false

        updateIpAddresses()
    }

    private fun stopServer() {
        prefs.serverEnabled = false
        SmsGatewayService.stop(this)

        binding.tvServerStatus.text = getString(R.string.server_stopped)
        binding.tvServerStatus.setTextColor(ContextCompat.getColor(this, R.color.error))

        binding.etWebSocketPort.isEnabled = true

        connectedDevices.clear()
        devicesAdapter.submitList(mutableListOf())
        updateDeviceCount()
    }

    private fun bindToService() {
        val intent = Intent(this, SmsGatewayService::class.java)
        bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    private fun unbindFromService() {
        if (serviceBound) {
            unbindService(serviceConnection)
            serviceBound = false
        }
    }

    private fun registerReceivers() {
        val filter = IntentFilter()
        filter.addAction(SmsWebSocketServer.ACTION_DEVICES_UPDATE)
        filter.addAction(SmsWebSocketServer.ACTION_LOG_UPDATE)
        LocalBroadcastManager.getInstance(this).registerReceiver(broadcastReceiver, filter)
    }

    private fun unregisterReceivers() {
        LocalBroadcastManager.getInstance(this).unregisterReceiver(broadcastReceiver)
    }

    private fun updateUI() {
        val service = gatewayService
        if (service != null && service.isRunning) {
            binding.switchServer.isChecked = true
            binding.tvServerStatus.text = getString(R.string.server_running)
            binding.tvServerStatus.setTextColor(ContextCompat.getColor(this, R.color.success))
            binding.etWebSocketPort.isEnabled = false
            updateConnectedDevices()
        }
    }

    private fun updateConnectedDevices() {
        val server = gatewayService?.getWebSocketServer()
        if (server != null) {
            val devices = server.getConnectedDevices()
            connectedDevices.clear()
            connectedDevices.addAll(devices)
            devicesAdapter.submitList(devices.toMutableList())
            updateDeviceCount()

            if (devices.isEmpty()) {
                binding.tvNoDevices.visibility = View.VISIBLE
                binding.rvConnectedDevices.visibility = View.GONE
            } else {
                binding.tvNoDevices.visibility = View.GONE
                binding.rvConnectedDevices.visibility = View.VISIBLE
            }
        }
    }

    private fun updateDeviceCount() {
        binding.tvDeviceCount.text = connectedDevices.size.toString()
    }

    private fun addLogEntry(log: WebSocketLog) {
        logEntries.add(log)
        if (logEntries.size > 500) {
            logEntries.removeAt(0)
        }
        logsAdapter.submitList(logEntries.toMutableList())
        binding.rvConsoleLogs.scrollToPosition(logEntries.size - 1)
    }

    private fun updateIpAddresses() {
        val wsPortText = binding.etWebSocketPort.text.toString()
        val wsPort: Int = if (wsPortText.isEmpty()) {
            PreferenceManager.DEFAULT_WS_PORT
        } else {
            wsPortText.toIntOrNull() ?: PreferenceManager.DEFAULT_WS_PORT
        }
        binding.tvIpAddresses.text = NetworkUtils.formatIpAddressesDisplay(wsPort)
    }

    private fun updateSimInfo() {
        try {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE)
                == PackageManager.PERMISSION_GRANTED) {

                val sims = smsHelper.getAvailableSims()
                val simText: String = if (sims.isNotEmpty()) {
                    sims.joinToString("\n") { "SIM ${it.getSlotNumber()}: ${it.carrierName}" }
                } else {
                    "No SIM cards detected"
                }
                binding.tvSimInfo.text = simText
            } else {
                binding.tvSimInfo.text = "Permission required"
            }
        } catch (e: Exception) {
            binding.tvSimInfo.text = "Unable to read SIM info"
        }
    }

    private fun requestPermissions() {
        val permissions = mutableListOf<String>()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.SEND_SMS)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.READ_SMS)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECEIVE_SMS) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.RECEIVE_SMS)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.READ_PHONE_STATE)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (permissions.isNotEmpty()) {
            permissionLauncher.launch(permissions.toTypedArray())
        } else {
            checkBatteryOptimization()
        }
    }

    private fun checkBatteryOptimization() {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!powerManager.isIgnoringBatteryOptimizations(packageName)) {
            AlertDialog.Builder(this)
                .setTitle("Battery Optimization")
                .setMessage("Please disable battery optimization for reliable background operation.")
                .setPositiveButton("Settings") { _, _ ->
                    try {
                        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                        intent.data = Uri.parse("package:$packageName")
                        startActivity(intent)
                    } catch (e: Exception) {
                        startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    }
                }
                .setNegativeButton("Later", null)
                .show()
        }
    }
}