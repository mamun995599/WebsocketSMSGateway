package com.websocketsmsgateway.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Parcelize
data class ReceivedSms(
    val phoneNumber: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
    val simSlot: Int = -1
) : Parcelable {

    fun getFormattedTimestamp(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    fun getSimDescription(): String {
        return when (simSlot) {
            0 -> "SIM 1"
            1 -> "SIM 2"
            else -> "Unknown"
        }
    }

    fun toMap(): HashMap<String, Any?> {
        val map = HashMap<String, Any?>()
        map["action"] = "received_sms"
        map["phone_number"] = phoneNumber
        map["message"] = message
        map["timestamp"] = timestamp
        map["sim"] = if (simSlot >= 0) simSlot + 1 else null
        map["sim_description"] = getSimDescription()
        map["formatted_time"] = getFormattedTimestamp()
        return map
    }
}