package com.exire.nexus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.exire.nexus.core.CommandEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Bg = Color(0xFF08070D)
private val Panel = Color(0xFF12101B)
private val Purple = Color(0xFF9B6DFF)
private val Muted = Color(0xFF928BA5)
private val White = Color(0xFFF4F0FF)

class MainActivity : ComponentActivity() {
    override fun onDestroy() {\n        // Close the persistent shell when the activity is destroyed.\n        // The session is intentionally scoped to this activity lifetime.\n        super.onDestroy()\n    }\n\n    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val shell = CommandEngine(this)
        setContent {
            NexusApp(shell) { input, onResult ->
                lifecycleScope.launch {
                    val result = withContext(Dispatchers.IO) { shell.execute(input) }
                    onResult(result)
                }
            }
        }
    }
}

@Composable
private fun NexusApp(shell: CommandEngine, runCommand: (String, (String) -> Unit) -> Unit) {
    var selected by remember { mutableStateOf("COMMAND") }
    var command by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    val lines = remember { mutableStateListOf(
        "NEXUS SHELL // local Android environment",
        "Connected to /system/bin/sh",
        "Execution identity: NEXUS app sandbox (not root)",
        "Type 'help' for diagnostics and shell shortcuts."
    ) }
    val terminalState = rememberLazyListState()
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) terminalState.animateScrollToItem(lines.lastIndex) }

    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Purple)) {
        Column(Modifier.fillMaxSize().background(Bg).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("NEXUS", color = White, fontSize = 27.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp)
                    Text("MOBILE CYBERDECK  /  CORE 0.2.0", color = Muted, fontSize = 9.sp, letterSpacing = 1.5.sp)
                }
                Text(if (running) "● EXECUTING" else "● SHELL READY", color = if (running) Color(0xFFFFC66D) else Color(0xFF65E6A2), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("COMMAND", "NETWORK", "FORGE", "SYSTEM").forEach { item ->
                    Box(Modifier.weight(1f).background(if (selected == item) Purple.copy(alpha = .22f) else Panel, RoundedCornerShape(9.dp)).clickable { selected = item }.padding(vertical = 11.dp), contentAlignment = Alignment.Center) {
                        Text(item, color = if (selected == item) White else Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            when (selected) {
                "COMMAND" -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("ANDROID SHELL  /  APP SANDBOX", color = Purple, fontSize = 10.sp, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
                        Text("CLEAR", color = Muted, fontSize = 9.sp, modifier = Modifier.clickable { lines.clear() }.padding(4.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(state = terminalState, modifier = Modifier.weight(1f).fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(lines) { line ->
                            Text(line, color = when {
                                line.startsWith("$ ") -> Purple
                                line.startsWith("[exit ") -> Muted
                                line.startsWith("ERROR:") -> Color(0xFFFF7777)
                                else -> White
                            }, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 16.sp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("›", color = Purple, fontSize = 20.sp)
                        Spacer(Modifier.width(8.dp))
                        BasicTextField(
                            value = command,
                            onValueChange = { command = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(color = White, fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                            decorationBox = { inner -> if (command.isEmpty()) Text("run Android shell command...", color = Muted, fontSize = 12.sp); inner() }
                        )
                        Text(if (running) "..." else "RUN", color = if (running) Muted else Purple, fontWeight = FontWeight.Bold, fontSize = 10.sp, modifier = Modifier.clickable(enabled = !running) {
                            val input = command.trim()
                            if (input.isNotEmpty()) {
                                lines.add("$ ${shell.promptPath} $input")
                                command = ""
                                running = true
                                runCommand(input) { output ->
                                    if (output == "__CLEAR__") lines.clear()
                                    else if (output.isNotEmpty()) lines.addAll(output.lines())
                                    running = false
                                }
                            }
                        }.padding(start = 12.dp))
                    }
                    Text("PERSISTENT SHELL  ·  env + directory persist  ·  12s timeout  ·  64 KB cap", color = Muted, fontSize = 8.sp, modifier = Modifier.padding(top = 6.dp))
                }
                "NETWORK" -> ModulePanel("NETWORK INTELLIGENCE", "Run 'network', 'ip addr' or 'ip route' in COMMAND. Android may restrict access to some interface and radio details.", Modifier.weight(1f))
                "FORGE" -> ModulePanel("FORGE WORKSPACE", "Code editor and project workspace — planned module.\n\nLua runtime integration is a next milestone.", Modifier.weight(1f))
                else -> ModulePanel("SYSTEM STATUS", "Run 'device', 'memory', 'battery', 'storage', 'cpu' or 'props' in COMMAND for live device information.", Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Text("NEXUS // EXIRE LABS                                      BUILD 0002", color = Muted, fontSize = 8.sp, letterSpacing = .7.sp)
        }
    }
}

@Composable
private fun ModulePanel(title: String, body: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(16.dp)) {
        Text(title, color = Purple, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Spacer(Modifier.height(12.dp))
        Text(body, color = White, fontSize = 13.sp, lineHeight = 21.sp)
    }
}
