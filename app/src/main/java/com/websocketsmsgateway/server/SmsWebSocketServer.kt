package com.websocketsmsgateway.server

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.google.gson.Gson
import com.websocketsmsgateway.model.ConnectedDevice
import com.websocketsmsgateway.model.ReceivedSms
import com.websocketsmsgateway.model.WebSocketLog
import com.websocketsmsgateway.util.SmsHelper
import org.java_websocket.WebSocket
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.server.WebSocketServer
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class SmsWebSocketServer(
    private val context: Context,
    port: Int
) : WebSocketServer(InetSocketAddress("0.0.0.0", port)) {

    companion object {
        private const val TAG = "SmsWebSocketServer"
        const val ACTION_DEVICES_UPDATE = "com.websocketsmsgateway.DEVICES_UPDATE"
        const val ACTION_LOG_UPDATE = "com.websocketsmsgateway.LOG_UPDATE"
        const val EXTRA_DEVICES = "devices"
    }

    private val gson = Gson()
    private val connectedDevices = ConcurrentHashMap<WebSocket, ConnectedDevice>()
    private val smsHelper = SmsHelper(context)

    override fun onOpen(conn: WebSocket, handshake: ClientHandshake) {
        val clientIp = conn.remoteSocketAddress?.address?.hostAddress ?: "unknown"
        val userAgent = handshake.getFieldValue("User-Agent")

        val device = ConnectedDevice(
            id = UUID.randomUUID().toString(),
            ipAddress = clientIp,
            userAgent = userAgent
        )
        connectedDevices[conn] = device

        Log.d(TAG, "New connection from: $clientIp")

        val simInfoList = mutableListOf<HashMap<String, Any?>>()
        try {
            val sims = smsHelper.getAvailableSims()
            for (sim in sims) {
                simInfoList.add(sim.toMap())
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting SIM info", e)
        }

        val welcomeMsg = HashMap<String, Any?>()
        welcomeMsg["action"] = "connected"
        welcomeMsg["message"] = "Connected to WebSocket SMS Gateway"
        welcomeMsg["timestamp"] = System.currentTimeMillis()
        welcomeMsg["available_sims"] = simInfoList
        welcomeMsg["available_actions"] = listOf("send_sms", "get_sims", "ping")
        welcomeMsg["incoming_messages"] = "You will receive 'received_sms' action when SMS arrives"

        conn.send(gson.toJson(welcomeMsg))

        broadcastDevicesUpdate()
        broadcastLog(WebSocketLog(
            type = WebSocketLog.LogType.CONNECTED,
            clientIp = clientIp,
            message = "Client connected"
        ))
    }

    override fun onClose(conn: WebSocket, code: Int, reason: String, remote: Boolean) {
        val device = connectedDevices.remove(conn)
        val clientIp = device?.ipAddress ?: "unknown"

        Log.d(TAG, "Connection closed: $clientIp")

        broadcastDevicesUpdate()
        broadcastLog(WebSocketLog(
            type = WebSocketLog.LogType.DISCONNECTED,
            clientIp = clientIp,
            message = "Client disconnected (code: $code)"
        ))
    }

    override fun onMessage(conn: WebSocket, message: String) {
        val clientIp = conn.remoteSocketAddress?.address?.hostAddress ?: "unknown"
        Log.d(TAG, "Received message from $clientIp: $message")

        try {
            @Suppress("UNCHECKED_CAST")
            val request = gson.fromJson(message, HashMap::class.java) as HashMap<String, Any?>
            val action = request["action"] as? String

            when (action) {
                "send_sms" -> handleSendSms(conn, request, clientIp)
                "get_sims" -> handleGetSims(conn, clientIp)
                "ping" -> handlePing(conn)
                else -> {
                    val error = HashMap<String, Any?>()
                    error["action"] = "error"
                    error["message"] = "Unknown action: $action"
                    error["available_actions"] = listOf("send_sms", "get_sims", "ping")
                    conn.send(gson.toJson(error))

                    broadcastLog(WebSocketLog(
                        type = WebSocketLog.LogType.ERROR,
                        clientIp = clientIp,
                        message = "Unknown action: $action"
                    ))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error processing message", e)

            val error = HashMap<String, Any?>()
            error["action"] = "error"
            error["message"] = "Error processing request: ${e.message}"
            conn.send(gson.toJson(error))

            broadcastLog(WebSocketLog(
                type = WebSocketLog.LogType.ERROR,
                clientIp = clientIp,
                message = "Error: ${e.message}"
            ))
        }
    }

    private fun handleSendSms(conn: WebSocket, request: HashMap<String, Any?>, clientIp: String) {
        val phoneNumber = (request["phone_number"] as? String)
            ?: (request["phone"] as? String)
            ?: (request["to"] as? String)

        val smsMessage = (request["message"] as? String)
            ?: (request["text"] as? String)

        val simValue = request["sim"]
        val simParam: String? = when (simValue) {
            is Number -> simValue.toInt().toString()
            is String -> simValue
            else -> null
        }
        val simSlot = smsHelper.parseSimParameter(simParam)

        if (phoneNumber.isNullOrBlank() || smsMessage.isNullOrBlank()) {
            val error = HashMap<String, Any?>()
            error["action"] = "send_sms_result"
            error["success"] = false
            error["message"] = "Missing required parameters: phone_number and message"
            conn.send(gson.toJson(error))

            broadcastLog(WebSocketLog(
                type = WebSocketLog.LogType.ERROR,
                clientIp = clientIp,
                message = "Send SMS failed: missing parameters"
            ))
            return
        }

        val result = smsHelper.sendSms(phoneNumber, smsMessage, simSlot)
        conn.send(gson.toJson(result.toMap()))

        broadcastLog(WebSocketLog(
            type = WebSocketLog.LogType.SEND_SMS,
            clientIp = clientIp,
            message = "SMS to $phoneNumber: ${if (result.success) "SUCCESS" else "FAILED"} (${result.simUsed})"
        ))
    }

    private fun handleGetSims(conn: WebSocket, clientIp: String) {
        val simMaps = mutableListOf<HashMap<String, Any?>>()
        try {
            val sims = smsHelper.getAvailableSims()
            for (sim in sims) {
                simMaps.add(sim.toMap())
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting SIMs", e)
        }

        val response = HashMap<String, Any?>()
        response["action"] = "sims_info"
        response["sims"] = simMaps
        response["count"] = simMaps.size
        response["timestamp"] = System.currentTimeMillis()

        conn.send(gson.toJson(response))

        broadcastLog(WebSocketLog(
            type = WebSocketLog.LogType.INFO,
            clientIp = clientIp,
            message = "Requested SIM info (${simMaps.size} SIMs)"
        ))
    }

    private fun handlePing(conn: WebSocket) {
        val pong = HashMap<String, Any?>()
        pong["action"] = "pong"
        pong["timestamp"] = System.currentTimeMillis()
        conn.send(gson.toJson(pong))
    }

    override fun onError(conn: WebSocket?, ex: Exception) {
        val clientIp = conn?.remoteSocketAddress?.address?.hostAddress ?: "server"
        Log.e(TAG, "WebSocket error for $clientIp", ex)

        if (conn != null) {
            connectedDevices.remove(conn)
            broadcastDevicesUpdate()
        }

        broadcastLog(WebSocketLog(
            type = WebSocketLog.LogType.ERROR,
            clientIp = clientIp,
            message = "Error: ${ex.message}"
        ))
    }

    override fun onStart() {
        Log.d(TAG, "WebSocket server started on port $port")
        connectionLostTimeout = 100
    }

    fun broadcastReceivedSms(receivedSms: ReceivedSms) {
        val message = gson.toJson(receivedSms.toMap())
        Log.d(TAG, "Broadcasting received SMS to ${connections.size} clients")
        broadcast(message)

        broadcastLog(WebSocketLog(
            type = WebSocketLog.LogType.RECEIVED_SMS,
            clientIp = "broadcast",
            message = "SMS from ${receivedSms.phoneNumber}: ${receivedSms.message.take(30)}..."
        ))
    }

    private fun broadcastDevicesUpdate() {
        val deviceBundles = arrayListOf<Bundle>()
        for (device in connectedDevices.values) {
            deviceBundles.add(device.toBundle())
        }

        val intent = Intent(ACTION_DEVICES_UPDATE)
        intent.putParcelableArrayListExtra(EXTRA_DEVICES, deviceBundles)
        LocalBroadcastManager.getInstance(context).sendBroadcast(intent)
    }

    private fun broadcastLog(log: WebSocketLog) {
        val intent = Intent(ACTION_LOG_UPDATE)
        intent.putExtra("timestamp", log.timestamp)
        intent.putExtra("type", log.type.name)
        intent.putExtra("clientIp", log.clientIp)
        intent.putExtra("message", log.message)
        LocalBroadcastManager.getInstance(context).sendBroadcast(intent)
    }

    fun getConnectedDevices(): List<ConnectedDevice> {
        return connectedDevices.values.toList()
    }

    fun getConnectionCount(): Int = connections.size
}