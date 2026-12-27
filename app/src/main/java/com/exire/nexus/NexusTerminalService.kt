package com.exire.nexus

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.exire.nexus.core.CommandEngine
import java.io.File

class NexusTerminalService : Service() {
    inner class LocalBinder : Binder() { fun getService() = this@NexusTerminalService }
    private val binder = LocalBinder()
    private lateinit var engine: CommandEngine
    var isForegroundActive by mutableStateOf(false)
        private set
    private val workspace: File by lazy { File(filesDir, "projects").apply { mkdirs() } }

    override fun onCreate() {
        super.onCreate()
        engine = CommandEngine(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "NEXUS background terminal", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Keeps the user-started NEXUS terminal session running"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val stopIntent = Intent(this, NexusTerminalService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(this, 10, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = Notification.Builder(this, CHANNEL_ID)
        val notification = builder
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setContentTitle("NEXUS terminal is active")
            .setContentText("Persistent shell running in the background")
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopPending)
            .build()
        startForeground(NOTIFICATION_ID, notification)
        isForegroundActive = true
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder
    fun execute(command: String) = engine.execute(command)
    fun promptPath() = engine.promptPath
    fun networkDetails() = engine.networkDetails()
    fun systemSnapshot() = engine.systemSnapshot()
    fun networkProbe(host: String, mode: String) = engine.networkProbe(host, mode)

    @Synchronized fun listProjectFiles(): List<String> =
        workspace.listFiles()?.filter { it.isFile && it.extension == "sh" }?.map { it.name }?.sorted().orEmpty()

    @Synchronized fun readProject(name: String): String {
        val file = safeProjectFile(name) ?: return ""
        return if (file.isFile) file.readText() else ""
    }

    @Synchronized fun saveProject(name: String, content: String): String {
        val file = safeProjectFile(name) ?: return "Invalid filename. Use letters, numbers, _ or -."
        return try { file.writeText(content); "Saved ${file.name}" }
        catch (e: Exception) { "Save failed: ${e.message ?: e.javaClass.simpleName}" }
    }

    @Synchronized fun deleteProject(name: String): String {
        val file = safeProjectFile(name) ?: return "Invalid filename"
        return if (file.isFile && file.delete()) "Deleted ${file.name}" else "File not found"
    }

    fun runProject(name: String): String {
        val file = safeProjectFile(name) ?: return "Invalid filename"
        if (!file.isFile) return "Save the script before running it."
        val quoted = file.absolutePath.replace("'", "'\\''")
        return engine.execute("sh '$quoted'")
    }

    private fun safeProjectFile(raw: String): File? {
        val clean = raw.trim().removeSuffix(".sh")
        if (!clean.matches(Regex("[A-Za-z0-9_-]{1,48}"))) return null
        return File(workspace, "$clean.sh")
    }

    override fun onDestroy() {
        isForegroundActive = false
        if (::engine.isInitialized) engine.close()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.exire.nexus.STOP_TERMINAL"
        private const val CHANNEL_ID = "nexus_terminal"
        private const val NOTIFICATION_ID = 4102
    }
}
