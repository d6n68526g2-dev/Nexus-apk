package com.exire.nexus.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Real Android system-shell command runner. Commands execute as the NEXUS app UID,
 * never as root. Each command starts a fresh shell process; cd persists in this class.
 */
class CommandEngine(private val context: Context) {
    private var workingDirectory: File = context.filesDir
    val promptPath: String get() = workingDirectory.absolutePath

    fun execute(raw: String): String {
        val input = raw.trim()
        if (input.isEmpty()) return ""
        val command = input.substringBefore(' ').lowercase()
        if (command == "cd" || input.startsWith("cd ")) return changeDirectory(input)
        return when (command) {
            "help" -> helpText()
            "device" -> deviceInfo()
            "network" -> networkInfo()
            "storage" -> storageInfo()
            "memory" -> memoryInfo()
            "battery" -> batteryInfo()
            "cpu" -> cpuInfo()
            "props" -> runShell("getprop")
            "clear" -> "__CLEAR__"
            else -> runShell(input)
        }
    }

    private fun runShell(command: String): String {
        val outputFile = File(context.cacheDir, "shell-${System.nanoTime()}.txt")
        var process: Process? = null
        return try {
            process = ProcessBuilder("/system/bin/sh", "-c", command)
                .directory(workingDirectory)
                .redirectErrorStream(true)
                .redirectOutput(outputFile)
                .start()
            if (!process.waitFor(12, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                "ERROR: command timed out after 12 seconds"
            } else {
                val bytes = outputFile.inputStream().use { stream ->
                    val buffer = ByteArray(65537)
                    var count = 0
                    while (count < buffer.size) {
                        val read = stream.read(buffer, count, buffer.size - count)
                        if (read < 0) break
                        count += read
                    }
                    buffer.copyOf(count)
                }
                val truncated = bytes.size > 65536
                val result = String(bytes.copyOf(minOf(bytes.size, 65536)), Charsets.UTF_8).trimEnd()
                buildString {
                    if (result.isNotEmpty()) append(result)
                    if (truncated) { if (isNotEmpty()) append('\n'); append("[output truncated at 64 KB]") }
                    if (isNotEmpty()) append('\n')
                    append("[exit ${process.exitValue()}]")
                }
            }
        } catch (e: Exception) {
            "ERROR: ${e.javaClass.simpleName}: ${e.message ?: "shell execution failed"}"
        } finally {
            process?.destroy()
            outputFile.delete()
        }
    }

    private fun changeDirectory(input: String): String {
        val target = input.removePrefix("cd").trim().ifEmpty { context.filesDir.absolutePath }
        val candidate = if (target.startsWith("/")) File(target) else File(workingDirectory, target)
        val resolved = try { candidate.canonicalFile } catch (_: Exception) { candidate }
        if (!resolved.exists()) return "cd: no such directory: $target"
        if (!resolved.isDirectory) return "cd: not a directory: $target"
        workingDirectory = resolved
        return ""
    }

    private fun helpText() = """
        NEXUS // ANDROID SHELL
        Any command is passed to /system/bin/sh.
        help       This command index
        cd [path]  Change working directory (persists)
        pwd        Current directory
        ls         List files
        whoami     App process identity
        id         UID and groups
        uname -a   Kernel and architecture
        getprop    Android system properties

        DEVICE DIAGNOSTICS
        device     Build and hardware details
        cpu        CPU model and core count
        memory     RAM and swap statistics
        battery    Battery level and charging status
        storage    Data and app storage capacity
        network    Active connection details
        props      Android system properties

        Commands run as NEXUS, not root. Android sandbox restrictions apply.
        Each command starts a fresh shell; cd persists. 12s timeout, 64 KB output cap.
    """.trimIndent()

    private fun deviceInfo() =
        "DEVICE\nManufacturer: ${Build.MANUFACTURER}\nBrand: ${Build.BRAND}\nModel: ${Build.MODEL}\nDevice: ${Build.DEVICE}\nProduct: ${Build.PRODUCT}\nBoard: ${Build.BOARD}\nAndroid: ${Build.VERSION.RELEASE}\nSDK: ${Build.VERSION.SDK_INT}\nBuild: ${Build.DISPLAY}\nSecurity patch: ${Build.VERSION.SECURITY_PATCH}\nABI: ${Build.SUPPORTED_ABIS.joinToString()}"

    private fun cpuInfo(): String {
        val model = File("/proc/cpuinfo").takeIf { it.canRead() }?.useLines { lines ->
            lines.firstOrNull { it.startsWith("model name") || it.startsWith("Hardware") || it.startsWith("Processor") }?.substringAfter(':')?.trim()
        } ?: "Not exposed by kernel"
        return "CPU\nModel: $model\nCores available to app: ${Runtime.getRuntime().availableProcessors()}\nArchitecture: ${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"}"
    }

    private fun memoryInfo(): String {
        val lines = File("/proc/meminfo").takeIf { it.canRead() }?.readLines().orEmpty()
        val selected = lines.filter { it.startsWith("MemTotal:") || it.startsWith("MemAvailable:") || it.startsWith("SwapTotal:") || it.startsWith("SwapFree:") }
        return "MEMORY\n" + selected.ifEmpty { listOf("Kernel memory statistics unavailable") }.joinToString("\n")
    }

    private fun batteryInfo(): String {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val status = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS)
        val state = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
            else -> "Unknown"
        }
        return "BATTERY\nLevel: ${if (level >= 0) "$level%" else "Unavailable"}\nStatus: $state"
    }

    private fun storageInfo(): String {
        val stat = StatFs(Environment.getDataDirectory().path)
        val app = StatFs(context.filesDir.path)
        return "STORAGE\nData total: ${stat.totalBytes / 1048576} MB\nData available: ${stat.availableBytes / 1048576} MB\nApp files available: ${app.availableBytes / 1048576} MB"
    }

    private fun networkInfo(): String {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return "NETWORK\nNo active network"
        val caps = manager.getNetworkCapabilities(network) ?: return "NETWORK\nCapabilities unavailable"
        val transports = buildList {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("Wi-Fi")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("Cellular")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("Ethernet")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)) add("Bluetooth")
        }.ifEmpty { listOf("Other") }
        return "NETWORK\nConnected: yes\nTransport: ${transports.joinToString()}\nInternet capability: ${caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)}\nValidated internet: ${caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)}\nMetered: ${manager.isActiveNetworkMetered}"
    }
}
