package cl.lumatv.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var channels by mutableStateOf<List<TvChannel>>(emptyList())
    private var favoriteUrls by mutableStateOf<Set<String>>(emptySet())
    private var statusMessage by mutableStateOf("Preparando catálogo…")
    private var isRefreshing by mutableStateOf(false)
    private lateinit var playlistPicker: androidx.activity.result.ActivityResultLauncher<Array<String>>
    private lateinit var exportPicker: androidx.activity.result.ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        favoriteUrls = getSharedPreferences("lumatv_ui", MODE_PRIVATE).getStringSet("favorites", emptySet())?.toSet().orEmpty()

        playlistPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) importPlaylist(uri)
        }
        exportPicker = registerForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri: Uri? ->
            if (uri != null) exportPlaylist(uri)
        }

        setContent {
            LumaHome(
                channels = channels,
                favoriteUrls = favoriteUrls,
                statusMessage = statusMessage,
                isRefreshing = isRefreshing,
                onToggleFavorite = ::toggleFavorite,
                onPlayChannel = ::playChannel,
                onImport = { playlistPicker.launch(arrayOf("*/*")) },
                onExport = { exportPicker.launch("LumaTV_Total.m3u8") },
                onRefresh = { refreshCatalog() }
            )
        }
        refreshCatalog()
    }

    private fun toggleFavorite(channel: TvChannel) {
        favoriteUrls = if (channel.url in favoriteUrls) favoriteUrls - channel.url else favoriteUrls + channel.url
        getSharedPreferences("lumatv_ui", MODE_PRIVATE).edit().putStringSet("favorites", favoriteUrls.toSet()).apply()
    }

    private fun playChannel(channel: TvChannel) {
        val intent = Intent("com.example.iptv.action.PLAY_CHANNEL")
            .setClassName("com.example.iptv", "com.example.iptv.MainActivity")
            .putExtra("stream_url", channel.url)
            .putExtra("channel_name", channel.name)
        try {
            startActivity(intent)
            statusMessage = "Abriendo PlayerOne · ${channel.name}"
        } catch (_: ActivityNotFoundException) {
            statusMessage = "PlayerOne no está instalado. Instálalo para reproducir este canal."
        }
    }

    private fun refreshCatalog() {
        if (isRefreshing) return
        isRefreshing = true
        lifecycleScope.launch {
            val cached = StartupAgent.loadCachedCatalog(this@MainActivity)
            if (channels.isEmpty() && cached.channels.isNotEmpty()) {
                channels = cached.channels
                statusMessage = cached.detail
            }
            val fresh = StartupAgent.refreshCatalog(this@MainActivity)
            if (fresh.channels.isNotEmpty()) channels = fresh.channels
            statusMessage = fresh.detail
            isRefreshing = false
        }
    }

    private fun exportPlaylist(uri: Uri) {
        val snapshot = channels.toList()
        if (snapshot.isEmpty()) {
            statusMessage = "No hay canales para exportar."
            return
        }
        statusMessage = "Guardando lista M3U8…"
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val output = contentResolver.openOutputStream(uri) ?: error("No se pudo abrir el destino")
                    output.bufferedWriter(Charsets.UTF_8).use { writer -> M3uExporter.write(snapshot, writer) }
                }
            }
            statusMessage = result.fold(
                { "Lista M3U8 guardada · ${snapshot.size} canales" },
                { "No se pudo exportar: ${it.message ?: "error de escritura"}" }
            )
        }
    }

    private fun importPlaylist(uri: Uri) {
        statusMessage = "Leyendo lista…"
        lifecycleScope.launch {
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader -> M3uParser.parse(reader) }
                        ?: emptyList()
                }
            }
            parsed.onSuccess { result ->
                channels = result
                statusMessage = if (result.isEmpty()) "No se encontraron canales válidos."
                else "Lista importada · ${result.size} canales"
            }.onFailure { statusMessage = "No se pudo leer el archivo M3U/M3U8." }
        }
    }
}

@Composable
private fun LumaHome(
    channels: List<TvChannel>,
    favoriteUrls: Set<String>,
    statusMessage: String,
    isRefreshing: Boolean,
    onToggleFavorite: (TvChannel) -> Unit,
    onPlayChannel: (TvChannel) -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
    onRefresh: () -> Unit
) {
    var selectedGroup by remember { mutableStateOf("Todas") }
    var searchText by remember { mutableStateOf("") }
    var debouncedSearch by remember { mutableStateOf("") }
    var sortByName by remember { mutableStateOf(false) }

    LaunchedEffect(searchText) {
        delay(180)
        debouncedSearch = searchText
    }

    val groupCounts = remember(channels) { channels.groupingBy { it.group }.eachCount() }
    val favoriteCount = remember(channels, favoriteUrls) { channels.count { it.url in favoriteUrls } }
    val groups = remember(channels) {
        listOf("Todas", "Favoritos") + channels.asSequence().map { it.group }.distinct().sorted().toList()
    }
    val visibleChannels = remember(channels, selectedGroup, debouncedSearch, favoriteUrls, sortByName) {
        val filtered = channels.filter { channel ->
            (selectedGroup == "Todas" ||
                (selectedGroup == "Favoritos" && channel.url in favoriteUrls) ||
                channel.group == selectedGroup) &&
                (debouncedSearch.isBlank() ||
                    channel.name.contains(debouncedSearch, ignoreCase = true) ||
                    channel.group.contains(debouncedSearch, ignoreCase = true))
        }
        if (sortByName) filtered.sortedBy { it.name.lowercase() } else filtered
    }

    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF101820)) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("Luma TV", style = MaterialTheme.typography.headlineSmall, color = Color(0xFFEAF7F7))
                        Text("Catálogo ligero · español", color = Color(0xFF9FB7BC), style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = onRefresh, enabled = !isRefreshing) {
                        Text(if (isRefreshing) "Actualizando…" else "Actualizar")
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = onImport, modifier = Modifier.weight(1f)) { Text("Importar") }
                    Button(onClick = onExport, enabled = channels.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Exportar M3U8") }
                }
                Text(statusMessage, color = Color(0xFFB9D9D9), style = MaterialTheme.typography.labelSmall)
                if (channels.isNotEmpty()) {
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Buscar canal o categoría") }
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${visibleChannels.size} / ${channels.size} canales", color = Color(0xFF9FB7BC), style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = { sortByName = !sortByName }) { Text(if (sortByName) "Orden: A-Z" else "Orden: catálogo") }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(groups, key = { it }) { group ->
                            val count = when (group) {
                                "Todas" -> channels.size
                                "Favoritos" -> favoriteCount
                                else -> groupCounts[group] ?: 0
                            }
                            FilterChip(
                                selected = selectedGroup == group,
                                onClick = { selectedGroup = group },
                                label = { Text("$group ($count)") }
                            )
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        items(visibleChannels, key = { it.url }) { channel ->
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable { onPlayChannel(channel) },
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF172830))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(channel.name, color = Color(0xFFEAF7F7), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                        Text(
                                            channel.group + (channel.language?.let { " · $it" } ?: ""),
                                            color = Color(0xFF9FB7BC),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1
                                        )
                                    }
                                    IconButton(onClick = { onToggleFavorite(channel) }) {
                                        Text(if (channel.url in favoriteUrls) "★" else "☆", color = Color(0xFFFFD166))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        "El catálogo aparecerá aquí al terminar la carga. También puedes importar tu propia lista.",
                        color = Color(0xFF9FB7BC),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Text("Toca un canal para abrirlo en PlayerOne. LumaTV mantiene solo el catálogo.", color = Color(0xFF66848A), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
