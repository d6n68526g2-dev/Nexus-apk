package com.exire.nexus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.exire.nexus.core.CommandEngine

private val Bg = Color(0xFF08070D)
private val Panel = Color(0xFF12101B)
private val Purple = Color(0xFF9B6DFF)
private val Muted = Color(0xFF928BA5)
private val White = Color(0xFFF4F0FF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val engine = CommandEngine(this)
        setContent { NexusApp(engine) }
    }
}

@Composable
private fun NexusApp(engine: CommandEngine) {
    var selected by remember { mutableStateOf("COMMAND") }
    var command by remember { mutableStateOf("") }
    val lines = remember { mutableStateListOf("NEXUS CORE // session initialized", "Type help to inspect available commands.") }
    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Purple)) {
        Column(Modifier.fillMaxSize().background(Bg).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("NEXUS", color = White, fontSize = 27.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp)
                    Text("MOBILE CYBERDECK  /  CORE 0.1.0", color = Muted, fontSize = 9.sp, letterSpacing = 1.5.sp)
                }
                Text("● ONLINE", color = Color(0xFF65E6A2), fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
                    Text("TERMINAL  /  LOCAL COMMAND ENGINE", color = Purple, fontSize = 10.sp, letterSpacing = 1.sp)
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(Modifier.weight(1f).fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(lines) { line -> Text(line, color = if (line.startsWith(">")) Purple else White, fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("›", color = Purple, fontSize = 20.sp)
                        Spacer(Modifier.width(8.dp))
                        BasicTextField(value = command, onValueChange = { command = it }, modifier = Modifier.weight(1f), singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(color = White, fontFamily = FontFamily.Monospace, fontSize = 12.sp), decorationBox = { inner -> if (command.isEmpty()) Text("enter command...", color = Muted, fontSize = 12.sp); inner() })
                        Text("RUN", color = Purple, fontWeight = FontWeight.Bold, fontSize = 10.sp, modifier = Modifier.clickable {
                            val input = command
                            if (input.isNotBlank()) {
                                lines.add("> $input")
                                val output = engine.execute(input)
                                if (output == "__CLEAR__") lines.clear() else lines.addAll(output.lines())
                                command = ""
                            }
                        }.padding(start = 12.dp))
                    }
                }
                "NETWORK" -> ModulePanel("NETWORK INTELLIGENCE", "Live transport diagnostics are available through the terminal command: network.\n\nNEXUS only inspects the device's current connection. It does not scan networks without explicit implementation and permission.", Modifier.weight(1f))
                "FORGE" -> ModulePanel("FORGE WORKSPACE", "Code editor and project workspace — planned module.\n\nLua runtime integration is a next milestone.", Modifier.weight(1f))
                else -> ModulePanel("SYSTEM STATUS", "Use terminal commands:\n\ndevice  — device and Android build info\nstorage — data partition capacity\nnetwork — active network transport", Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Text("NEXUS // EXIRE LABS                                      BUILD 0001", color = Muted, fontSize = 8.sp, letterSpacing = .7.sp)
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
