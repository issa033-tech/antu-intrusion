package com.iss.antiintrusion

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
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
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TabRow(selectedTabIndex = tab) {
            listOf("Accueil", "Réseau", "Réglages").forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
            }
        }
        when (tab) { 0 -> Home(); 1 -> Network(); else -> SettingsScreen() }
    }
}

@Composable
fun ToggleRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun AppCard(a: AppRisk, onAsk: () -> Unit) {
    val ctx = LocalContext.current
    Card(
        Modifier.fillMaxWidth(),
        colors = if (a.known) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer) else CardDefaults.cardColors()
    ) {
        Column(Modifier.padding(12.dp)) {
            Text("${a.label}  (risque ${a.score})", style = MaterialTheme.typography.titleMedium)
            Text(a.pkg, style = MaterialTheme.typography.bodySmall)
            val tags = listOfNotNull(if (a.known) "STALKERWARE CONNU" else null) + a.granted + listOfNotNull(
                if (a.sideloaded) "HORS BOUTIQUE" else null,
                if (a.accessibility) "ACCESSIBILITÉ" else null,
                if (a.deviceAdmin) "ADMIN APPAREIL" else null)
            Text(tags.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
            Row {
                TextButton(onClick = onAsk) { Text("Claude") }
                TextButton(onClick = {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text("Réglages") }
                TextButton(onClick = {
                    ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text("Désinstaller") }
            }
        }
    }
}

@Composable
fun Home() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<AppRisk>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var showAll by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<String?>(null) }
    var question by remember { mutableStateOf("") }
    var accesses by remember { mutableStateOf<Result<List<AppOps.Access>>?>(null) }
    val vpnOn by State.vpnOn.collectAsState()
    val watchOn by State.watchOn.collectAsState()
    val events by State.events.collectAsState()

    fun rescan() {
        loading = true
        scope.launch {
            apps = withContext(Dispatchers.Default) { Scanner.scan(ctx) }
            accesses = withContext(Dispatchers.Default) { AppOps.recent(ctx) }
            loading = false
        }
    }
    fun ask(mode: String, text: String) {
        answer = "Analyse en cours…"
        scope.launch { answer = withContext(Dispatchers.IO) { ClaudeClient.ask(ctx, mode, text) } }
    }
    fun startVpn() { ctx.startService(Intent(ctx, DnsVpnService::class.java)) }
    fun startWatch() { ContextCompat.startForegroundService(ctx, Intent(ctx, WatchService::class.java)) }

    LaunchedEffect(Unit) { rescan() }
    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) startVpn()
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { startWatch() }

    val score = Scanner.globalScore(apps)
    val color = when { score >= 80 -> Color(0xFF2E7D32); score >= 50 -> Color(0xFFEF6C00); else -> Color(0xFFC62828) }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (loading) Text("Analyse…", style = MaterialTheme.typography.titleLarge)
                    else {
                        Text("$score", fontSize = 56.sp, fontWeight = FontWeight.Bold, color = color)
                        Text(Scanner.label(score), style = MaterialTheme.typography.titleMedium, color = color)
                        Text("${apps.size} app(s) avec signaux · ${apps.count { it.known }} stalkerware connu(s)", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { rescan() }) { Text("Rescanner") }
                }
            }
        }
        item {
            ToggleRow("Filtre réseau (DNS)", "Bloque traqueurs et domaines de stalkerwares", vpnOn) { on ->
                if (on) { val i = VpnService.prepare(ctx); if (i != null) vpnLauncher.launch(i) else startVpn() }
                else ctx.startService(Intent(ctx, DnsVpnService::class.java).setAction(DnsVpnService.ACTION_STOP))
            }
        }
        item {
            ToggleRow("Alertes en direct", "Micro, caméra, nouvelles installations", watchOn) { on ->
                if (on) { if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else startWatch() }
                else ctx.stopService(Intent(ctx, WatchService::class.java))
            }
        }
        if (events.isNotEmpty()) {
            item { Text("Dernières alertes", style = MaterialTheme.typography.titleMedium) }
            items(events.take(5)) { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
        item { Text(if (apps.isEmpty()) "Aucune menace détectée" else "Apps à surveiller", style = MaterialTheme.typography.titleMedium) }
        items(if (showAll) apps else apps.take(5)) { a -> AppCard(a) { ask("app", Scanner.summary(a)) } }
        if (apps.size > 5) item { TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Réduire" else "Voir tout (${apps.size})") } }

        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Accès récents micro / caméra / position", style = MaterialTheme.typography.titleMedium)
                    val r = accesses
                    when {
                        r == null -> Text("…")
                        r.isSuccess && r.getOrThrow().isNotEmpty() ->
                            r.getOrThrow().take(10).forEach { Text("${it.whenText()} — ${it.what} : ${it.pkg}", style = MaterialTheme.typography.bodySmall) }
                        else -> Text("Indisponible. Voir Réglages pour activer (commande ADB, une seule fois).", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Question de sécurité à Claude", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(question, { question = it }, Modifier.fillMaxWidth(), placeholder = { Text("Ex : pourquoi ma batterie chute ?") })
                    Button(onClick = { if (question.isNotBlank()) ask("question", question) }, enabled = question.isNotBlank()) { Text("Envoyer") }
                    Text("Seul le texte de ta question est envoyé.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    answer?.let {
        AlertDialog(onDismissRequest = { answer = null }, confirmButton = { TextButton(onClick = { answer = null }) { Text("OK") } },
            title = { Text("Avis de Claude") }, text = { Text(it, modifier = Modifier.verticalScroll(rememberScrollState())) })
    }
}

@Composable
fun Network() {
    val vpnOn by State.vpnOn.collectAsState()
    val blocked by State.blocked.collectAsState()
    val domains by State.domains.collectAsState()
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Text(if (vpnOn) "Filtre actif · $blocked requêtes bloquées" else "Filtre inactif — active-le depuis Accueil", style = MaterialTheme.typography.titleMedium)
            Text("Journal des domaines contactés (rouge = bloqué)", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
        }
        items(domains) {
            Text(if (it.blocked) "✕ ${it.name}" else it.name, color = if (it.blocked) Color(0xFFC62828) else Color.Unspecified, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun SettingsScreen() {
    val ctx: Context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(Prefs.url(ctx)) }
    var token by remember { mutableStateOf(Prefs.token(ctx)) }
    var result by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Connexion à Claude", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Adresse du serveur (https://…)") }, singleLine = true)
        OutlinedTextField(token, { token = it }, Modifier.fillMaxWidth(), label = { Text("Jeton d'accès (APP_TOKEN)") }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { Prefs.save(ctx, url, token); result = "Enregistré." }) { Text("Enregistrer") }
            OutlinedButton(onClick = {
                Prefs.save(ctx, url, token); result = "Test en cours…"
                scope.launch { result = withContext(Dispatchers.IO) { ClaudeClient.ask(ctx, "question", "Réponds uniquement : connexion OK") } }
            }) { Text("Tester") }
        }
        if (result.isNotEmpty()) Text(result)
        HorizontalDivider()
        Text("Activer « Accès récents » (optionnel)", style = MaterialTheme.typography.titleMedium)
        Text("Branche le téléphone à un PC (débogage USB activé) et lance cette commande une seule fois :", style = MaterialTheme.typography.bodySmall)
        SelectionContainer { Text("adb shell pm grant com.iss.antiintrusion android.permission.GET_APP_OPS_STATS", style = MaterialTheme.typography.bodyMedium) }
        HorizontalDivider()
        Text("Version 0.3.0 · Analyse locale, rien n'est envoyé sans ton action.", style = MaterialTheme.typography.bodySmall)
    }
}
