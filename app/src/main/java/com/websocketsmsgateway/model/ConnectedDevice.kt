package com.websocketsmsgateway.model

import android.os.Bundle
import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Parcelize
data class ConnectedDevice(
    val id: String,
    val ipAddress: String,
    val connectedAt: Long = System.currentTimeMillis(),
    val userAgent: String? = null
) : Parcelable {

    fun getFormattedConnectedTime(): String {
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        return sdf.format(Date(connectedAt))
    }

    fun getConnectionDuration(): String {
        val durationMs = System.currentTimeMillis() - connectedAt
        val seconds = (durationMs / 1000) % 60
        val minutes = (durationMs / (1000 * 60)) % 60
        val hours = (durationMs / (1000 * 60 * 60))

        return when {
            hours > 0 -> String.format("%02d:%02d:%02d", hours, minutes, seconds)
            minutes > 0 -> String.format("%02d:%02d", minutes, seconds)
            else -> String.format("%d sec", seconds)
        }
    }

    fun toBundle(): Bundle {
        val bundle = Bundle()
        bundle.putString("id", id)
        bundle.putString("ip", ipAddress)
        bundle.putLong("connectedAt", connectedAt)
        bundle.putString("userAgent", userAgent)
        return bundle
    }

    companion object {
        fun fromBundle(bundle: Bundle): ConnectedDevice {
            return ConnectedDevice(
                id = bundle.getString("id", ""),
                ipAddress = bundle.getString("ip", ""),
                connectedAt = bundle.getLong("connectedAt", System.currentTimeMillis()),
                userAgent = bundle.getString("userAgent")
            )
        }
    }
}