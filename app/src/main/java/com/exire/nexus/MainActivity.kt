package com.exire.nexus

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Bg = Color(0xFF08070D)
private val Panel = Color(0xFF12101B)
private val Purple = Color(0xFF9B6DFF)
private val Muted = Color(0xFF928BA5)
private val White = Color(0xFFF4F0FF)
private val Green = Color(0xFF65E6A2)

class MainActivity : ComponentActivity() {
    private var terminalService by mutableStateOf<NexusTerminalService?>(null)
    private var bound = false

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        startTerminalService()
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            terminalService = (binder as? NexusTerminalService.LocalBinder)?.getService()
        }
        override fun onServiceDisconnected(name: ComponentName?) { terminalService = null }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NexusApp(
                service = terminalService,
                startBackground = { requestAndStartService() },
                runCommand = { input, onResult ->
                    lifecycleScope.launch {
                        val result = withContext(Dispatchers.IO) {
                            terminalService?.execute(input) ?: "ERROR: terminal service is not connected"
                        }
                        onResult(result)
                    }
                },
                runProject = { name, onResult ->
                    lifecycleScope.launch {
                        val result = withContext(Dispatchers.IO) {
                            terminalService?.runProject(name) ?: "ERROR: terminal service is not connected"
                        }
                        onResult(result)
                    }
                },
                runNetworkProbe = { host, mode, onResult ->
                    lifecycleScope.launch {
                        val result = withContext(Dispatchers.IO) {
                            terminalService?.networkProbe(host, mode) ?: "ERROR: terminal service is not connected"
                        }
                        onResult(result)
                    }
                }
            )
        }
    }

    override fun onStart() {
        super.onStart()
        bound = bindService(Intent(this, NexusTerminalService::class.java), connection, Context.BIND_AUTO_CREATE)
    }

    override fun onStop() {
        if (bound) {
            unbindService(connection)
            bound = false
            terminalService = null
        }
        super.onStop()
    }

    private fun requestAndStartService() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else startTerminalService()
    }

    private fun startTerminalService() {
        val intent = Intent(this, NexusTerminalService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ContextCompat.startForegroundService(this, intent)
        else startService(intent)
    }
}

@Composable
private fun NexusApp(
    service: NexusTerminalService?,
    startBackground: () -> Unit,
    runCommand: (String, (String) -> Unit) -> Unit,
    runProject: (String, (String) -> Unit) -> Unit,
    runNetworkProbe: (String, String, (String) -> Unit) -> Unit
) {
    var selected by remember { mutableStateOf("COMMAND") }
    var command by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    val lines = remember { mutableStateListOf(
        "NEXUS SHELL // local Android environment",
        "Connected to /system/bin/sh",
        "Execution identity: NEXUS app sandbox (not root)",
        "Type 'help' for diagnostics and shell shortcuts."
    ) }
    val terminalState = rememberLazyListState()
    var networkText by remember { mutableStateOf("Loading network diagnostics…") }
    var systemText by remember { mutableStateOf("Loading device diagnostics…") }
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) terminalState.animateScrollToItem(lines.lastIndex) }
    LaunchedEffect(selected, service, refreshKey) {
        if (service != null && selected == "NETWORK") networkText = withContext(Dispatchers.IO) { service.networkDetails() }
        if (service != null && selected == "SYSTEM") systemText = withContext(Dispatchers.IO) { service.systemSnapshot() }
    }

    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Purple)) {
        Column(Modifier.fillMaxSize().background(Bg).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("NEXUS", color = White, fontSize = 27.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp)
                    Text("MOBILE CYBERDECK  /  CORE 0.4.0", color = Muted, fontSize = 9.sp, letterSpacing = 1.5.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (service != null) "● SERVICE READY" else "● SERVICE OFFLINE", color = if (service != null) Green else Color(0xFFFFC66D), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text("BACKGROUND", color = Muted, fontSize = 8.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("COMMAND", "NETWORK", "FORGE", "SYSTEM").forEach { item ->
                    Box(Modifier.weight(1f).background(if (selected == item) Purple.copy(alpha = .22f) else Panel, RoundedCornerShape(9.dp)).clickable { selected = item }.padding(vertical = 11.dp), contentAlignment = Alignment.Center) {
                        Text(item, color = if (selected == item) White else Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            when (selected) {
                "COMMAND" -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("ANDROID SHELL  /  APP SANDBOX", color = Purple, fontSize = 10.sp, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
                        Text("CLEAR", color = Muted, fontSize = 9.sp, modifier = Modifier.clickable { lines.clear() }.padding(4.dp))
                    }
                    Spacer(Modifier.height(8.dp))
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
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("›", color = Purple, fontSize = 20.sp)
                        Spacer(Modifier.width(8.dp))
                        BasicTextField(value = command, onValueChange = { command = it }, modifier = Modifier.weight(1f), singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(color = White, fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                            decorationBox = { inner -> if (command.isEmpty()) Text("run Android shell command...", color = Muted, fontSize = 12.sp); inner() })
                        Text(if (running) "..." else "RUN", color = if (running) Muted else Purple, fontWeight = FontWeight.Bold, fontSize = 10.sp,
                            modifier = Modifier.clickable(enabled = !running) {
                                val input = command.trim()
                                if (input.isNotEmpty()) {
                                    lines.add("$ ${service?.promptPath() ?: "/"} $input")
                                    command = ""
                                    running = true
                                    runCommand(input) { output ->
                                        if (output == "__CLEAR__") lines.clear()
                                        else if (output.isNotEmpty()) lines.addAll(output.forDisplay().lines())
                                        running = false
                                    }
                                }
                            }.padding(start = 12.dp))
                    }
                    Text("Persistent shell · use KEEP ALIVE to continue after leaving the app", color = Muted, fontSize = 8.sp, modifier = Modifier.padding(top = 5.dp))
                    Spacer(Modifier.height(7.dp))
                    ActionButton(if (service?.isForegroundActive == true) "BACKGROUND SERVICE ACTIVE" else "KEEP TERMINAL ALIVE", startBackground, enabled = service?.isForegroundActive != true)
                }
                "NETWORK" -> NetworkWorkspace(
                    details = networkText,
                    refresh = { refreshKey++ },
                    runProbe = runNetworkProbe
                )
                "FORGE" -> ForgeWorkspace(service, runProject)
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("DEVICE / SYSTEM MONITOR", color = Purple, fontSize = 10.sp, modifier = Modifier.weight(1f))
                        Text("REFRESH", color = Purple, fontSize = 10.sp, modifier = Modifier.clickable { refreshKey++ }.padding(6.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    InfoPanel(systemText, Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(9.dp))
            Text("NEXUS // EXIRE LABS                                      BUILD 0004", color = Muted, fontSize = 8.sp, letterSpacing = .7.sp)
        }
    }
}


@Composable
private fun NetworkWorkspace(
    details: String,
    refresh: () -> Unit,
    runProbe: (String, String, (String) -> Unit) -> Unit
) {
    var host by remember { mutableStateOf("example.com") }
    var probeOutput by remember { mutableStateOf("Run DNS LOOKUP to resolve a hostname or PING to test reachability.") }
    var probing by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("NETWORK INTELLIGENCE", color = Purple, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text("Connection inspection and reachability tools", color = Muted, fontSize = 9.sp)
            }
            Text("REFRESH", color = Purple, fontSize = 10.sp, modifier = Modifier.clickable(onClick = refresh).padding(6.dp))
        }
        Spacer(Modifier.height(8.dp))
        InfoPanel(details, Modifier.weight(1f))
        Spacer(Modifier.height(8.dp))
        Text("ACTIVE PROBES", color = Purple, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        BasicTextField(
            value = host,
            onValueChange = { host = it },
            modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(8.dp)).padding(11.dp),
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(color = White, fontFamily = FontFamily.Monospace, fontSize = 12.sp),
            decorationBox = { inner -> if (host.isEmpty()) Text("Hostname or IP address", color = Muted, fontSize = 12.sp); inner() }
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(if (probing) "WORKING…" else "DNS LOOKUP", {
                probing = true
                runProbe(host, "dns") { result -> probeOutput = result; probing = false }
            }, enabled = !probing && host.isNotBlank(), modifier = Modifier.weight(1f))
            ActionButton(if (probing) "WORKING…" else "PING x4", {
                probing = true
                runProbe(host, "ping") { result -> probeOutput = result; probing = false }
            }, enabled = !probing && host.isNotBlank(), modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(7.dp))
        InfoPanel(probeOutput, Modifier.heightIn(min = 70.dp, max = 150.dp))
        Text("DNS uses Android's resolver. Ping uses the device's available ping utility. Results depend on network and OS restrictions.", color = Muted, fontSize = 8.sp, lineHeight = 12.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun ForgeWorkspace(service: NexusTerminalService?, runProject: (String, (String) -> Unit) -> Unit) {
    var files by remember { mutableStateOf(emptyList<String>()) }
    var fileName by remember { mutableStateOf("main.sh") }
    var code by remember { mutableStateOf("#!/system/bin/sh\necho \"Hello from NEXUS FORGE\"\nuname -a\n") }
    var status by remember { mutableStateOf("Scripts are stored privately inside NEXUS/projects.") }
    var output by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    fun reload() { files = service?.listProjectFiles().orEmpty() }
    LaunchedEffect(service) { reload() }

    Column(Modifier.fillMaxSize()) {
        Text("FORGE // SCRIPT WORKSPACE", color = Purple, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(7.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(value = fileName, onValueChange = { fileName = it }, modifier = Modifier.weight(1f).background(Panel, RoundedCornerShape(8.dp)).padding(10.dp),
                singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(color = White, fontSize = 12.sp, fontFamily = FontFamily.Monospace))
            Text("NEW", color = Purple, fontSize = 10.sp, modifier = Modifier.clickable { fileName = "script_${files.size + 1}.sh"; code = "#!/system/bin/sh\n" }.padding(8.dp))
            Text("SAVE", color = Green, fontSize = 10.sp, modifier = Modifier.clickable {
                status = service?.saveProject(fileName, code) ?: "Terminal service unavailable"
                reload()
            }.padding(8.dp))
            Text(if (running) "..." else "RUN", color = Purple, fontSize = 10.sp, modifier = Modifier.clickable(enabled = !running) {
                status = service?.saveProject(fileName, code) ?: "Terminal service unavailable"
                running = true
                runProject(fileName) { result -> output = result; running = false }
            }.padding(8.dp))
            Text("DELETE", color = Color(0xFFFF7777), fontSize = 10.sp, modifier = Modifier.clickable {
                status = service?.deleteProject(fileName) ?: "Terminal service unavailable"
                output = ""
                reload()
            }.padding(8.dp))
        }
        Spacer(Modifier.height(7.dp))
        Text("PROJECT FILES", color = Muted, fontSize = 9.sp)
        Row(Modifier.fillMaxWidth().heightIn(max = 42.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            files.forEach { name ->
                Text(name, color = if (name == fileName) White else Muted, fontSize = 10.sp,
                    modifier = Modifier.background(Panel, RoundedCornerShape(6.dp)).clickable {
                        fileName = name
                        code = service?.readProject(name).orEmpty()
                        status = "Opened $name"
                    }.padding(7.dp))
            }
        }
        Spacer(Modifier.height(7.dp))
        BasicTextField(value = code, onValueChange = { code = it }, modifier = Modifier.weight(1f).fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(12.dp),
            textStyle = androidx.compose.ui.text.TextStyle(color = Color(0xFFD9D0F5), fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 17.sp))
        Text(status, color = Muted, fontSize = 9.sp, modifier = Modifier.padding(top = 6.dp))
        if (output.isNotEmpty()) {
            Text("RUN OUTPUT", color = Purple, fontSize = 9.sp, modifier = Modifier.padding(top = 5.dp))
            Text(output.forDisplay().take(1800), color = White, fontFamily = FontFamily.Monospace, fontSize = 9.sp, lineHeight = 13.sp,
                modifier = Modifier.fillMaxWidth().heightIn(max = 90.dp).background(Panel, RoundedCornerShape(8.dp)).padding(8.dp))
        }
        Text("Shell scripts run as the NEXUS app UID — not root. No Lua runtime yet.", color = Muted, fontSize = 8.sp, modifier = Modifier.padding(top = 5.dp))
    }
}

private fun String.forDisplay(): String =
    replace("\\n", "\n").replace("\\r", "\n")

@Composable
private fun InfoPanel(text: String, modifier: Modifier = Modifier) {
    LazyColumn(modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(12.dp)) {
        item {
            Text(text.forDisplay(), color = White, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun ActionButton(label: String, onClick: () -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().background(if (enabled) Purple.copy(alpha = .22f) else Panel, RoundedCornerShape(9.dp))
        .clickable(enabled = enabled, onClick = onClick).padding(12.dp), contentAlignment = Alignment.Center) {
        Text(label, color = if (enabled) White else Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}
