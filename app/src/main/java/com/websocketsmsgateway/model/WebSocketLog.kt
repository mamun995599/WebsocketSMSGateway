package com.websocketsmsgateway.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class WebSocketLog(
    val timestamp: Long = System.currentTimeMillis(),
    val type: LogType,
    val clientIp: String,
    val message: String
) {

    enum class LogType {
        CONNECTED,
        DISCONNECTED,
        SEND_SMS,
        RECEIVED_SMS,
        ERROR,
        INFO
    }

    fun getFormattedTimestamp(): String {
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    fun getTypeLabel(): String {
        return when (type) {
            LogType.CONNECTED -> "CONN"
            LogType.DISCONNECTED -> "DISC"
            LogType.SEND_SMS -> "SEND"
            LogType.RECEIVED_SMS -> "RECV"
            LogType.ERROR -> "ERR"
            LogType.INFO -> "INFO"
        }
    }
}