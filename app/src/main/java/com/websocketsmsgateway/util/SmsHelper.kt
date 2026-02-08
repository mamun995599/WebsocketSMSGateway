package com.websocketsmsgateway.util

import android.content.Context
import android.telephony.SmsManager
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.util.Log
import com.websocketsmsgateway.model.SimInfo
import com.websocketsmsgateway.model.SmsResponse
import java.util.Locale

class SmsHelper(private val context: Context) {

    companion object {
        private const val TAG = "SmsHelper"
    }

    fun getAvailableSims(): List<SimInfo> {
        val simList = mutableListOf<SimInfo>()

        try {
            val subscriptionManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE)
                    as SubscriptionManager

            val subscriptionInfoList: List<SubscriptionInfo>? =
                subscriptionManager.activeSubscriptionInfoList

            if (subscriptionInfoList != null) {
                for ((index, info) in subscriptionInfoList.withIndex()) {
                    val simInfo = SimInfo(
                        slotIndex = info.simSlotIndex,
                        subscriptionId = info.subscriptionId,
                        carrierName = info.carrierName?.toString() ?: "Unknown",
                        displayName = info.displayName?.toString() ?: "SIM ${index + 1}",
                        number = info.number ?: ""
                    )
                    simList.add(simInfo)
                }
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Permission denied for reading SIM info", e)
        } catch (e: Exception) {
            Log.e(TAG, "Error getting SIM info", e)
        }

        return simList
    }

    fun sendSms(phoneNumber: String, message: String, simSlot: Int? = null): SmsResponse {
        return try {
            val smsManager = getSmsManager(simSlot)

            if (smsManager == null) {
                return SmsResponse(
                    success = false,
                    message = "SIM $simSlot not available or invalid",
                    simUsed = null
                )
            }

            val simUsedDescription = getSimDescription(simSlot)

            if (message.length > 160) {
                val parts = smsManager.divideMessage(message)
                smsManager.sendMultipartTextMessage(phoneNumber, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(phoneNumber, null, message, null, null)
            }

            SmsResponse(
                success = true,
                message = "SMS sent successfully to $phoneNumber",
                simUsed = simUsedDescription
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send SMS", e)
            SmsResponse(
                success = false,
                message = "Failed to send SMS: ${e.message}",
                simUsed = null
            )
        }
    }

    private fun getSmsManager(simSlot: Int?): SmsManager? {
        return try {
            if (simSlot == null) {
                context.getSystemService(SmsManager::class.java)
            } else {
                val subscriptionId = getSubscriptionIdForSlot(simSlot)

                if (subscriptionId != null && subscriptionId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                    context.getSystemService(SmsManager::class.java)
                        ?.createForSubscriptionId(subscriptionId)
                } else {
                    Log.w(TAG, "No valid subscription found for SIM slot $simSlot")
                    null
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting SmsManager", e)
            null
        }
    }

    private fun getSubscriptionIdForSlot(simSlot: Int): Int? {
        return try {
            val subscriptionManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE)
                    as SubscriptionManager

            val slotIndex = simSlot - 1
            val subscriptionInfoList = subscriptionManager.activeSubscriptionInfoList

            if (subscriptionInfoList != null) {
                for (info in subscriptionInfoList) {
                    if (info.simSlotIndex == slotIndex) {
                        return info.subscriptionId
                    }
                }
            }
            null
        } catch (e: Exception) {
            Log.e(TAG, "Error getting subscription ID", e)
            null
        }
    }

    private fun getSimDescription(simSlot: Int?): String {
        return when (simSlot) {
            1 -> "SIM 1"
            2 -> "SIM 2"
            else -> "Default SIM"
        }
    }

    fun parseSimParameter(simParam: String?): Int? {
        if (simParam.isNullOrBlank()) return null

        val lowerParam = simParam.lowercase(Locale.ROOT).trim()

        return when (lowerParam) {
            "1", "sim1" -> 1
            "2", "sim2" -> 2
            else -> {
                try {
                    val num = simParam.toInt()
                    if (num in 1..2) num else null
                } catch (e: NumberFormatException) {
                    null
                }
            }
        }
    }
}