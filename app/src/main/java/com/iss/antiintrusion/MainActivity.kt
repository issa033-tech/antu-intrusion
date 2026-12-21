package com.iss.antiintrusion

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { App() } }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<AppRisk>>(emptyList()) }
    var answer by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val vpnOn by State.vpnOn.collectAsState()
    val watchOn by State.watchOn.collectAsState()
    val blocked by State.blocked.collectAsState()
    val events by State.events.collectAsState()

    fun startVpn() { ctx.startService(Intent(ctx, DnsVpnService::class.java)) }
    fun startWatch() { ContextCompat.startForegroundService(ctx, Intent(ctx, WatchService::class.java)) }

    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) startVpn()
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { startWatch() }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp).statusBarsPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Anti-Intrusion", style = MaterialTheme.typography.headlineMedium)
            Text("Tout est local. Rien n'est envoyé sans ton action.", style = MaterialTheme.typography.bodySmall)
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Filtre réseau (DNS)", style = MaterialTheme.typography.titleMedium)
                    Text("$blocked requêtes bloquées", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = vpnOn, onCheckedChange = { on ->
                    if (on) { val i = VpnService.prepare(ctx); if (i != null) vpnLauncher.launch(i) else startVpn() }
                    else ctx.startService(Intent(ctx, DnsVpnService::class.java).setAction(DnsVpnService.ACTION_STOP))
                })
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Alertes micro / caméra", style = MaterialTheme.typography.titleMedium)
                    Text("Ne peut pas identifier l'app (limite Android)", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = watchOn, onCheckedChange = { on ->
                    if (on) { if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else startWatch() }
                    else ctx.stopService(Intent(ctx, WatchService::class.java))
                })
            }
        }
        if (events.isNotEmpty()) {
            item { Text("Dernières alertes", style = MaterialTheme.typography.titleMedium) }
            items(events) { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
        item {
            Button(onClick = {
                loading = true
                scope.launch { apps = withContext(Dispatchers.Default) { Scanner.scan(ctx) }; loading = false }
            }) { Text(if (loading) "Analyse…" else "Scanner les applications") }
        }
        items(apps) { a ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("${a.label}  (risque ${a.score})", style = MaterialTheme.typography.titleMedium)
                    Text(a.pkg, style = MaterialTheme.typography.bodySmall)
                    val tags = a.granted + listOfNotNull(
                        if (a.sideloaded) "HORS BOUTIQUE" else null,
                        if (a.accessibility) "ACCESSIBILITÉ" else null,
                        if (a.deviceAdmin) "ADMIN APPAREIL" else null)
                    Text(tags.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = {
                        answer = "Analyse en cours…"
                        scope.launch { answer = withContext(Dispatchers.IO) { ClaudeClient.analyse(Scanner.summary(a)) } }
                    }) { Text("Demander à Claude") }
                }
            }
        }
    }
    answer?.let {
        AlertDialog(onDismissRequest = { answer = null }, confirmButton = { TextButton(onClick = { answer = null }) { Text("OK") } },
            title = { Text("Avis de Claude") }, text = { Text(it) })
    }
}
