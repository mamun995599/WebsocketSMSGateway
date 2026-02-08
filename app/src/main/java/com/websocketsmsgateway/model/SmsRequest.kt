package com.websocketsmsgateway.model

data class SmsRequest(
    val phoneNumber: String,
    val message: String,
    val sim: Int? = null
) {
    fun isValid(): Boolean = phoneNumber.isNotBlank() && message.isNotBlank()
}