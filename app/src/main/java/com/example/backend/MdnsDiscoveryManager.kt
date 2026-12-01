package com.example.backend

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo

class MdnsDiscoveryManager(
    context: Context,
    private val logStore: MovinLogStore,
) {
    private val nsdManager: NsdManager? =
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var registeredPort: Int = -1

    @Synchronized
    fun register(port: Int) {
        val manager = nsdManager ?: return
        if (registrationListener != null && registeredPort == port) return
        unregister()

        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "movin"
            serviceType = "_http._tcp."
            setPort(port)
        }

        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                logStore.append("bridge", "OK", "mDNS broadcasting ${info.serviceName}.local (_http._tcp:$port).")
            }

            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                logStore.append("bridge", "WARN", "mDNS registration failed (code $errorCode).")
                registrationListener = null
                registeredPort = -1
            }

            override fun onServiceUnregistered(info: NsdServiceInfo) {
                logStore.append("bridge", "INFO", "mDNS broadcast stopped.")
            }

            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                logStore.append("bridge", "WARN", "mDNS unregister failed (code $errorCode).")
            }
        }

        runCatching {
            manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
            registrationListener = listener
            registeredPort = port
        }.onFailure { exc ->
            logStore.append("bridge", "WARN", "mDNS unavailable: ${exc.message}")
            registrationListener = null
            registeredPort = -1
        }
    }

    @Synchronized
    fun unregister() {
        val listener = registrationListener ?: return
        registrationListener = null
        registeredPort = -1
        runCatching {
            nsdManager?.unregisterService(listener)
        }
    }
}
