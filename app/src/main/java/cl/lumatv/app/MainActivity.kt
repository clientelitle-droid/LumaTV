package cl.lumatv.app

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var channels by mutableStateOf<List<TvChannel>>(emptyList())
    private var statusMessage by mutableStateOf("Conectando con el catálogo público…")
    private var isRefreshing by mutableStateOf(false)
    private var selectedChannel by mutableStateOf<TvChannel?>(null)
    private var playbackMessage by mutableStateOf("")
    private lateinit var player: ExoPlayer
    private lateinit var playlistPicker: androidx.activity.result.ActivityResultLauncher<Array<String>>
    private lateinit var exportPicker: androidx.activity.result.ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        player = ExoPlayer.Builder(this).build()
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                playbackMessage = "No se pudo reproducir esta señal (${error.errorCodeName}). Prueba otra fuente del canal."
            }
        })

        playlistPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) importPlaylist(uri)
        }
        exportPicker = registerForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri: Uri? ->
            if (uri != null) exportPlaylist(uri)
        }

        setContent {
            LumaHome(
                channels = channels,
                statusMessage = statusMessage,
                isRefreshing = isRefreshing,
                selectedChannel = selectedChannel,
                player = player,
                playbackMessage = playbackMessage,
                onPlay = { playChannel(it) },
                onStopPlayback = {
                    player.stop()
                    selectedChannel = null
                    playbackMessage = ""
                },
                onImport = { playlistPicker.launch(arrayOf("*/*")) },
                onExport = { exportPicker.launch("LumaTV_Total.m3u8") },
                onRefresh = { refreshCatalog() }
            )
        }
        refreshCatalog()
    }

    private fun playChannel(channel: TvChannel) {
        selectedChannel = channel
        playbackMessage = "Conectando con ${channel.name}…"
        player.stop()
        player.setMediaItem(MediaItem.fromUri(channel.url))
        player.prepare()
        player.playWhenReady = true
    }

    override fun onStop() {
        if (::player.isInitialized) player.pause()
        super.onStop()
    }

    override fun onDestroy() {
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }

    private fun refreshCatalog() {
        if (isRefreshing) return
        isRefreshing = true
        lifecycleScope.launch {
            val result = StartupAgent.loadCatalog(this@MainActivity)
            channels = result.channels
            statusMessage = result.detail
            isRefreshing = false
        }
    }

    private fun exportPlaylist(uri: Uri) {
        val snapshot = channels.toList()
        if (snapshot.isEmpty()) {
            statusMessage = "No hay canales para exportar. Carga primero el catálogo completo."
            return
        }
        statusMessage = "Preparando lista M3U8…"
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val output = contentResolver.openOutputStream(uri)
                        ?: error("No se pudo abrir el archivo de destino")
                    output.bufferedWriter(Charsets.UTF_8).use { writer ->
                        writer.write(M3uExporter.export(snapshot))
                    }
                }
            }
            result.onSuccess {
                statusMessage = "Lista maestra exportada · ${snapshot.size} canales · UTF-8"
            }.onFailure { error ->
                statusMessage = "No se pudo exportar la lista: ${error.message ?: "error de escritura"}"
            }
        }
    }

    private fun importPlaylist(uri: Uri) {
        statusMessage = "Leyendo lista…"
        lifecycleScope.launch {
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                        M3uParser.parse(reader.readText())
                    } ?: emptyList()
                }
            }
            parsed.onSuccess { result ->
                channels = result
                selectedChannel = null
                player.stop()
                statusMessage = if (result.isEmpty()) {
                    "No se encontraron canales válidos. Comprueba que sea una lista M3U/M3U8."
                } else {
                    "Lista importada · ${result.size} canales"
                }
            }.onFailure {
                statusMessage = "No se pudo leer el archivo. Prueba con otra lista."
            }
        }
    }
}

@Composable
private fun LumaHome(
    channels: List<TvChannel>,
    statusMessage: String,
    isRefreshing: Boolean,
    selectedChannel: TvChannel?,
    player: ExoPlayer,
    playbackMessage: String,
    onPlay: (TvChannel) -> Unit,
    onStopPlayback: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
    onRefresh: () -> Unit
) {
    var selectedGroup by androidx.compose.runtime.remember { mutableStateOf("Todas") }
    var searchText by androidx.compose.runtime.remember { mutableStateOf("") }

    val groups = listOf("Todas") + channels.map { it.group }.distinct().sorted()
    val visibleChannels = channels.filter { channel ->
        (selectedGroup == "Todas" || channel.group == selectedGroup) &&
            channel.name.contains(searchText, ignoreCase = true)
    }

    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF101820)) {
            if (selectedChannel != null) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = onStopPlayback) { Text("← Canales") }
                        Text(
                            selectedChannel.name,
                            color = Color(0xFFEAF7F7),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                        factory = { context ->
                            PlayerView(context).apply {
                                this.player = player
                                useController = true
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                            }
                        },
                        update = { it.player = player }
                    )
                    Text(
                        playbackMessage.ifBlank { "Si la señal no conecta, vuelve a canales y prueba otra alternativa." },
                        color = Color(0xFFB9D9D9),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(onClick = {
                        player.seekTo(0)
                        player.prepare()
                        player.playWhenReady = true
                    }) { Text("Reintentar señal") }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Luma TV", style = MaterialTheme.typography.headlineMedium, color = Color(0xFFEAF7F7))
                    Text("Televisión en español · Chile, Latinoamérica y España", color = Color(0xFF9FB7BC))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = onRefresh, enabled = !isRefreshing, modifier = Modifier.weight(1f)) {
                            Text(if (isRefreshing) "Actualizando…" else "Actualizar canales")
                        }
                        Button(onClick = onImport, modifier = Modifier.weight(1f)) {
                            Text("Importar M3U")
                        }
                    }
                    Button(
                        onClick = onExport,
                        enabled = channels.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Exportar lista total · M3U8")
                    }
                    Text(statusMessage, color = Color(0xFFB9D9D9), style = MaterialTheme.typography.bodySmall)

                    if (channels.isNotEmpty()) {
                        OutlinedTextField(
                            value = searchText,
                            onValueChange = { searchText = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Buscar canal") }
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(groups) { group ->
                                FilterChip(
                                    selected = selectedGroup == group,
                                    onClick = { selectedGroup = group },
                                    label = { Text(group) }
                                )
                            }
                        }
                        Text(
                            "${visibleChannels.size} canales · ${groups.size - 1} categorías",
                            color = Color(0xFF9FB7BC),
                            style = MaterialTheme.typography.labelMedium
                        )
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(visibleChannels, key = { it.url }) { channel ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    border = BorderStroke(1.dp, Color(0xFF29434A)),
                                    onClick = { onPlay(channel) }
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(channel.name, color = Color(0xFF183036), style = MaterialTheme.typography.titleMedium)
                                        Text("${channel.group} · Tocar para reproducir", color = Color(0xFF48636A), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            "El catálogo se carga desde listas públicas. Si no hay conexión, puedes importar una lista M3U.",
                            color = Color(0xFF9FB7BC),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Text("Fuentes: Nexonic Verified · categorías de Cristal Clear Xuper", color = Color(0xFF66848A), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
