package com.exire.nexus.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.LinkProperties
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Persistent pipe-backed Android shell. Runs as the app UID, never root. */
class CommandEngine(private val context: Context) {
    private var shellProcess: Process? = null
    private var shellInput: java.io.BufferedWriter? = null
    private var outputQueue = LinkedBlockingQueue<String>()
    @Volatile private var currentDirectory = context.filesDir.absolutePath
    val promptPath: String get() = currentDirectory

    @Synchronized
    fun execute(raw: String): String {
        val input = raw.trim()
        if (input.isEmpty()) return ""
        return when (input.substringBefore(' ').lowercase()) {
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

    private fun startShell() {
        val process = ProcessBuilder("/system/bin/sh")
            .directory(File(currentDirectory).takeIf { it.isDirectory } ?: context.filesDir)
            .redirectErrorStream(true).start()
        shellProcess = process
        shellInput = process.outputStream.bufferedWriter(Charsets.UTF_8)
        outputQueue = LinkedBlockingQueue()
        val queue = outputQueue
        Thread({
            try {
                BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { reader ->
                    while (true) queue.put(reader.readLine() ?: break)
                }
            } catch (_: Exception) {
            } finally {
                queue.offer(END_OF_STREAM)
            }
        }, "NEXUS-shell-output").apply { isDaemon = true; start() }
    }

    private fun runShell(command: String): String {
        return try {
            if (shellProcess?.isAlive != true || shellInput == null) startShell()
            val marker = "__NEXUS_${System.nanoTime()}__"
            val writer = shellInput ?: return "ERROR: shell session unavailable"
            writer.write(command)
            writer.newLine()
            writer.write("printf '\\n%s|%s|%s\\n' '$marker' \$? \$PWD")
            writer.newLine()
            writer.flush()

            val output = StringBuilder()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12)
            while (true) {
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0) {
                    stopShell()
                    return "ERROR: command timed out after 12 seconds; shell session reset"
                }
                val line = outputQueue.poll(remaining, TimeUnit.NANOSECONDS)
                    ?: run {
                        stopShell()
                        return "ERROR: command timed out after 12 seconds; shell session reset"
                    }
                if (line == END_OF_STREAM) {
                    stopShell()
                    return (output.toString().trimEnd() + "\n[shell exited; next command starts a new session]").trim()
                }
                if (line.startsWith("$marker|")) {
                    val meta = line.removePrefix("$marker|")
                    val exitCode = meta.substringBefore('|').toIntOrNull() ?: 0
                    currentDirectory = meta.substringAfter('|', currentDirectory).ifBlank { currentDirectory }
                    return buildString {
                        if (output.isNotEmpty()) append(output)
                        if (output.length >= MAX_OUTPUT) {
                            if (isNotEmpty()) append('\n')
                            append("[output truncated at 64 KB]")
                        }
                        if (isNotEmpty()) append('\n')
                        append("[exit $exitCode]")
                    }
                }
                if (output.length < MAX_OUTPUT) {
                    if (output.isNotEmpty()) output.append('\n')
                    output.append(line.take(MAX_OUTPUT - output.length))
                }
            }
            ""
        } catch (e: Exception) {
            stopShell()
            "ERROR: ${e.javaClass.simpleName}: ${e.message ?: "shell execution failed"}"
        }
    }

    @Synchronized fun close() = stopShell()

    private fun stopShell() {
        try { shellInput?.close() } catch (_: Exception) {}
        shellInput = null
        shellProcess?.destroyForcibly()
        shellProcess = null
        outputQueue.clear()
    }

    private fun helpText() = """
        NEXUS // PERSISTENT ANDROID SHELL
        Commands share one long-lived /system/bin/sh session.
        help       Command index
        cd [path]  Change directory (persists)
        pwd        Current working directory
        export     Environment variables persist
        alias      Shell aliases persist
        ls         List files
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
        Session persists until app closes or shell resets.
        12s command timeout, 64 KB output cap. No PTY/job control yet.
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


    fun systemSnapshot(): String {
        val runtime = Runtime.getRuntime()
        val processMemory = (runtime.totalMemory() - runtime.freeMemory()) / 1048576
        val processMax = runtime.maxMemory() / 1048576
        val uptime = android.os.SystemClock.elapsedRealtime() / 1000
        val load = File("/proc/loadavg").takeIf { it.canRead() }?.readText()?.trim() ?: "Unavailable"
        val app = context.applicationInfo
        val appUid = android.os.Process.myUid()
        val appInfo = "APP RUNTIME\nPackage: ${context.packageName}\nUID: $appUid\nPID: ${android.os.Process.myPid()}\nApp heap used: $processMemory MB\nApp heap limit: $processMax MB\nDevice uptime: ${uptime / 3600}h ${(uptime % 3600) / 60}m\nProcess state: active\nData directory: ${app.dataDir}"
        return listOf(deviceInfo(), cpuInfo(), memoryInfo(), batteryInfo(), storageInfo(), appInfo, "SYSTEM LOAD\nLoad average: $load").joinToString("\n\n")
    }

    fun networkProbe(hostInput: String, mode: String): String {
        val host = hostInput.trim().removePrefix("https://").removePrefix("http://").substringBefore('/')
        if (!host.matches(Regex("[A-Za-z0-9.-]{1,253}")) || host.startsWith(".") || host.endsWith(".") || host.contains("..")) {
            return "ERROR: enter a valid hostname or IP address"
        }
        return when (mode.lowercase()) {
            "ping" -> runShell("ping -c 4 '$host'")
            "dns" -> try {
                val started = System.nanoTime()
                val addresses = java.net.InetAddress.getAllByName(host)
                val elapsed = (System.nanoTime() - started) / 1_000_000
                "DNS LOOKUP\nHost: $host\nResolved in: ${elapsed} ms\nAddresses:\n" + addresses.joinToString("\n") { "  ${it.hostAddress}" }
            } catch (e: Exception) {
                "DNS LOOKUP FAILED\nHost: $host\n${e.message ?: e.javaClass.simpleName}"
            }
            else -> "ERROR: unknown network probe"
        }
    }
    fun networkDetails(): String {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return "NETWORK\nNo active network"
        val caps = manager.getNetworkCapabilities(network)
        val props: LinkProperties? = manager.getLinkProperties(network)
        val transports = caps?.let {
            buildList {
                if (it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("Wi-Fi")
                if (it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("Cellular")
                if (it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("Ethernet")
                if (it.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
                if (it.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)) add("Bluetooth")
            }.ifEmpty { listOf("Other") }
        } ?: listOf("Unknown")
        val addresses = props?.linkAddresses?.map { it.address.hostAddress }?.joinToString("\n  ") ?: "Unavailable"
        val dns = props?.dnsServers?.mapNotNull { it.hostAddress }?.joinToString("\n  ") ?: "Unavailable"
        val gateway = props?.routes?.firstOrNull { it.destination.prefixLength == 0 }?.gateway?.hostAddress ?: "Unavailable"
        return buildString {
            append("NETWORK INTELLIGENCE\n")
            append("Connected: ${if (caps != null) "yes" else "unknown"}\n")
            append("Transport: ${transports.joinToString()}\n")
            append("Interface: ${props?.interfaceName ?: "Unavailable"}\n")
            append("Internet validated: ${caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ?: false}\n")
            append("Metered: ${manager.isActiveNetworkMetered}\n")
            append("IP addresses:\n  $addresses\n")
            append("Default gateway: $gateway\n")
            append("DNS servers:\n  $dns\n")
            append("\nUse COMMAND for ping, traceroute (if available), ip addr, ip route and nslookup.")
        }
    }

    companion object {
        private const val MAX_OUTPUT = 65536
        private const val END_OF_STREAM = "__NEXUS_END_OF_STREAM__"
    }
}