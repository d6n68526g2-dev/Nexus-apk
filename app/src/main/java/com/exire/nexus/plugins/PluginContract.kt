package com.exire.nexus.plugins

data class PluginManifest(
    val id: String,
    val name: String,
    val version: String,
    val requestedCapabilities: Set<String>
)

interface NexusPlugin {
    val manifest: PluginManifest
    fun onLoad(api: NexusPluginApi)
    fun onUnload()
}

interface NexusPluginApi {
    fun registerCommand(name: String, handler: (List<String>) -> String)
    fun log(message: String)
}
