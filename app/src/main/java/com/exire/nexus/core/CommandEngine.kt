package com.exire.nexus.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.os.StatFs

class CommandEngine(private val context: Context) {
    fun execute(raw: String): String {
        val parts = raw.trim().split(Regex("\\s+"), limit = 2)
        val command = parts.firstOrNull()?.lowercase().orEmpty()
        return when (command) {
            "", "help" -> """
                NEXUS COMMAND INDEX
                help       Show available commands
                device     Android device information
                network    Current network transport
                storage    App-visible data partition capacity
                clear      Clear terminal output
            """.trimIndent()
            "device" -> "DEVICE\nManufacturer: ${Build.MANUFACTURER}\nModel: ${Build.MODEL}\nAndroid: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
            "network" -> networkInfo()
            "storage" -> {
                val stat = StatFs(Environment.getDataDirectory().path)
                val total = stat.totalBytes / (1024 * 1024)
                val free = stat.availableBytes / (1024 * 1024)
                "STORAGE\nData partition: ${total} MB\nAvailable: ${free} MB"
            }
            "clear" -> "__CLEAR__"
            else -> "Unknown command: $command\nType 'help' for commands."
        }
    }

    private fun networkInfo(): String {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return "NETWORK\nNo active network"
        val caps = manager.getNetworkCapabilities(network) ?: return "NETWORK\nCapabilities unavailable"
        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Other"
        }
        return "NETWORK\nStatus: Connected\nTransport: $transport\nInternet capability: ${caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)}"
    }
}
