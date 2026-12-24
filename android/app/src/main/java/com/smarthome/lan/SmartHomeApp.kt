package com.smarthome.lan

import android.app.Application
import android.content.Context
import android.net.wifi.WifiManager
import uniffi.smarthome_ffi.SmartHomeClient

/**
 * Holds the single long-lived [SmartHomeClient] instance (the Rust core,
 * reached through UniFFI). The client's config file (device registry with
 * local keys/tokens) lives under this app's private, non-backed-up
 * filesDir — see android:allowBackup="false" in the manifest — so local
 * secrets never leave the device via a cloud backup either.
 */
class SmartHomeApp : Application() {
    lateinit var client: SmartHomeClient
        private set

    override fun onCreate() {
        super.onCreate()
        client = SmartHomeClient(filesDir.absolutePath)
    }

    /** Acquires a Wi-Fi multicast lock so UDP broadcasts (Tuya 6666/6667, mDNS) are received during scans. */
    fun acquireMulticastLock(): WifiManager.MulticastLock? {
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
        return wifi.createMulticastLock("smarthome_lan_scan").apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }
    }
}
