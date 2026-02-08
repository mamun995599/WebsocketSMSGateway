package com.websocketsmsgateway.model

data class SmsResponse(
    val success: Boolean,
    val message: String,
    val simUsed: String? = null,
    val timestamp: Long = System.currentTimeMillis()
) {
    fun toMap(): HashMap<String, Any?> {
        val map = HashMap<String, Any?>()
        map["action"] = "send_sms_result"
        map["success"] = success
        map["message"] = message
        map["sim_used"] = simUsed
        map["timestamp"] = timestamp
        return map
    }
}