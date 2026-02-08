package com.websocketsmsgateway

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.websocketsmsgateway.model.ReceivedSms
import com.websocketsmsgateway.receiver.SmsReceiver
import com.websocketsmsgateway.server.SmsWebSocketServer
import com.websocketsmsgateway.util.NetworkUtils
import com.websocketsmsgateway.util.PreferenceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SmsGatewayService : Service() {

    companion object {
        private const val TAG = "SmsGatewayService"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "websocket_sms_gateway_channel"

        const val ACTION_START = "com.websocketsmsgateway.START"
        const val ACTION_STOP = "com.websocketsmsgateway.STOP"
        const val EXTRA_WS_PORT = "ws_port"

        fun start(context: Context, wsPort: Int) {
            val intent = Intent(context, SmsGatewayService::class.java)
            intent.action = ACTION_START
            intent.putExtra(EXTRA_WS_PORT, wsPort)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, SmsGatewayService::class.java)
            intent.action = ACTION_STOP
            context.startService(intent)
        }
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var webSocketServer: SmsWebSocketServer? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var wsPort = PreferenceManager.DEFAULT_WS_PORT

    var isRunning = false
        private set

    private val smsReceivedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == SmsReceiver.ACTION_SMS_RECEIVED) {
                val receivedSms: ReceivedSms? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(SmsReceiver.EXTRA_RECEIVED_SMS, ReceivedSms::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(SmsReceiver.EXTRA_RECEIVED_SMS)
                }

                if (receivedSms != null) {
                    Log.d(TAG, "Received SMS to broadcast: ${receivedSms.phoneNumber}")
                    webSocketServer?.broadcastReceivedSms(receivedSms)
                }
            }
        }
    }

    inner class LocalBinder : Binder() {
        fun getService(): SmsGatewayService = this@SmsGatewayService
    }

    override fun onBind(intent: Intent): IBinder {
        return binder
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        acquireWakeLock()
        registerSmsReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                wsPort = intent.getIntExtra(EXTRA_WS_PORT, PreferenceManager.DEFAULT_WS_PORT)
                startServer()
            }
            ACTION_STOP -> {
                stopServer()
                stopSelf()
            }
        }

        return START_STICKY
    }

    private fun startServer() {
        if (isRunning) return

        startForeground(NOTIFICATION_ID, createNotification())

        serviceScope.launch {
            try {
                webSocketServer = SmsWebSocketServer(applicationContext, wsPort)
                webSocketServer?.isReuseAddr = true
                webSocketServer?.start()
                Log.d(TAG, "WebSocket server started on port $wsPort")

                isRunning = true
                updateNotification()

            } catch (e: Exception) {
                Log.e(TAG, "Failed to start server", e)
                stopServer()
            }
        }
    }

    private fun stopServer() {
        isRunning = false

        try {
            webSocketServer?.stop(1000)
            webSocketServer = null
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping WebSocket server", e)
        }

        releaseWakeLock()
    }

    private fun registerSmsReceiver() {
        val filter = IntentFilter(SmsReceiver.ACTION_SMS_RECEIVED)
        LocalBroadcastManager.getInstance(this).registerReceiver(smsReceivedReceiver, filter)
    }

    private fun unregisterSmsReceiver() {
        try {
            LocalBroadcastManager.getInstance(this).unregisterReceiver(smsReceivedReceiver)
        } catch (e: Exception) {
            Log.e(TAG, "Error unregistering SMS receiver", e)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            channel.description = getString(R.string.notification_channel_desc)
            channel.setShowBadge(false)

            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK

        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, SmsGatewayService::class.java)
        stopIntent.action = ACTION_STOP

        val stopPendingIntent = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val ips = NetworkUtils.getAllIpAddresses().joinToString(", ")
        val connectedCount = webSocketServer?.getConnectionCount() ?: 0

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("WebSocket SMS Gateway Running")
            .setContentText("Port: $wsPort | Clients: $connectedCount")
            .setStyle(NotificationCompat.BigTextStyle()
                .bigText("WebSocket Port: $wsPort\nConnected Clients: $connectedCount\nIPs: $ips"))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(pendingIntent)
            .addAction(R.drawable.ic_stop, "Stop", stopPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun updateNotification() {
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.notify(NOTIFICATION_ID, createNotification())
    }

    private fun acquireWakeLock() {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "WebSocketSmsGateway::WakeLock"
        )
        wakeLock?.acquire(10 * 60 * 1000L)
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) {
                it.release()
            }
        }
        wakeLock = null
    }

    fun getWebSocketServer(): SmsWebSocketServer? = webSocketServer
    fun getWsPort(): Int = wsPort

    override fun onDestroy() {
        unregisterSmsReceiver()
        stopServer()
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
    }
}