package com.websocketsmsgateway.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsMessage
import android.telephony.SubscriptionManager
import android.util.Log
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.websocketsmsgateway.model.ReceivedSms

class SmsReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "SmsReceiver"
        const val ACTION_SMS_RECEIVED = "com.websocketsmsgateway.SMS_RECEIVED"
        const val EXTRA_RECEIVED_SMS = "received_sms"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION) {
            Log.d(TAG, "SMS received broadcast")

            val bundle = intent.extras ?: return

            try {
                @Suppress("UNCHECKED_CAST")
                val pdus = bundle.get("pdus") as? Array<Any> ?: return
                val format = bundle.getString("format")

                val subscriptionId = bundle.getInt("subscription", -1)
                val simSlot = getSimSlotFromSubscriptionId(context, subscriptionId)

                val messages = mutableListOf<SmsMessage>()
                for (pdu in pdus) {
                    val smsMessage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        SmsMessage.createFromPdu(pdu as ByteArray, format)
                    } else {
                        @Suppress("DEPRECATION")
                        SmsMessage.createFromPdu(pdu as ByteArray)
                    }
                    messages.add(smsMessage)
                }

                if (messages.isEmpty()) return

                val sender = messages[0].displayOriginatingAddress ?: "Unknown"
                val timestamp = messages[0].timestampMillis

                val fullMessage = StringBuilder()
                for (msg in messages) {
                    fullMessage.append(msg.messageBody ?: "")
                }

                val receivedSms = ReceivedSms(
                    phoneNumber = sender,
                    message = fullMessage.toString(),
                    timestamp = timestamp,
                    simSlot = simSlot
                )

                Log.d(TAG, "SMS from $sender on SIM slot $simSlot")

                val broadcastIntent = Intent(ACTION_SMS_RECEIVED)
                broadcastIntent.putExtra(EXTRA_RECEIVED_SMS, receivedSms)
                LocalBroadcastManager.getInstance(context).sendBroadcast(broadcastIntent)

            } catch (e: Exception) {
                Log.e(TAG, "Error processing received SMS", e)
            }
        }
    }

    private fun getSimSlotFromSubscriptionId(context: Context, subscriptionId: Int): Int {
        if (subscriptionId == -1) return -1

        return try {
            val subscriptionManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE)
                    as SubscriptionManager

            val subscriptionInfo = subscriptionManager.getActiveSubscriptionInfo(subscriptionId)
            subscriptionInfo?.simSlotIndex ?: -1
        } catch (e: Exception) {
            Log.e(TAG, "Error getting SIM slot", e)
            -1
        }
    }
}