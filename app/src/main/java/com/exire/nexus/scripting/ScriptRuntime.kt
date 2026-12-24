package com.exire.nexus.scripting

/**
 * Runtime boundary for the embedded scripting engine.
 * Lua execution will be added behind this interface; scripts must receive only
 * explicitly granted NEXUS capabilities, never unrestricted Android context.
 */
interface ScriptRuntime {
    fun execute(source: String, timeoutMillis: Long = 2_000): ScriptResult
}

data class ScriptResult(val output: String, val success: Boolean)
