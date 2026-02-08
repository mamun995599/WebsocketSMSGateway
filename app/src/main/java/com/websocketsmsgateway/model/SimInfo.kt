package com.websocketsmsgateway.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class SimInfo(
    val slotIndex: Int,
    val subscriptionId: Int,
    val carrierName: String,
    val displayName: String,
    val number: String
) : Parcelable {

    fun getSlotNumber(): Int = slotIndex + 1

    fun toMap(): HashMap<String, Any?> {
        val map = HashMap<String, Any?>()
        map["slot"] = getSlotNumber()
        map["slotIndex"] = slotIndex
        map["subscriptionId"] = subscriptionId
        map["carrier"] = carrierName
        map["displayName"] = displayName
        map["number"] = number
        return map
    }
}