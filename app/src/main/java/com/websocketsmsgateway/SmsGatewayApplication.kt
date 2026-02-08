package com.websocketsmsgateway

import android.app.Application
import com.websocketsmsgateway.util.PreferenceManager

class SmsGatewayApplication : Application() {

    lateinit var preferenceManager: PreferenceManager
        private set

    override fun onCreate() {
        super.onCreate()
        preferenceManager = PreferenceManager(this)
    }
}