package cl.lumatv.app

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var channels by mutableStateOf<List<TvChannel>>(emptyList())
    private var statusMessage by mutableStateOf("Preparando catálogo de canales de Chile…")
    private var catalogLoading by mutableStateOf(false)
    private lateinit var playlistPicker: androidx.activity.result.ActivityResultLauncher<Array<String>>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        playlistPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) importPlaylist(uri)
        }

        setContent {
            LumaHome(
                channels = channels,
                statusMessage = statusMessage,
                catalogLoading = catalogLoading,
                onImport = { playlistPicker.launch(arrayOf("*/*")) },
                onRefreshCatalog = { loadPublicCatalog() }
            )
        }
        loadPublicCatalog()
    }

    private fun loadPublicCatalog() {
        if (catalogLoading) return
        catalogLoading = true
        statusMessage = "Buscando canales en español y comprobando sus señales…"
        lifecycleScope.launch {
            runCatching { PublicCatalogRepository().loadOnlineSpanishChannels() }
                .onSuccess { available ->
                    channels = available
                    statusMessage = if (available.isEmpty()) {
                        "No encontramos señales HTTPS disponibles en este momento. Puedes importar tu propia lista."
                    } else {
                        "Catálogo actualizado: ${available.size} señales respondieron a la comprobación."
                    }
                }
                .onFailure { error ->
                    statusMessage = "No se pudo actualizar el catálogo: ${error.message ?: "sin conexión"}"
                }
            catalogLoading = false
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
                statusMessage = if (result.isEmpty()) {
                    "No se encontraron canales válidos. Comprueba que sea una lista M3U/M3U8."
                } else {
                    "Lista cargada: ${result.size} canales."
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
    catalogLoading: Boolean,
    onImport: () -> Unit,
    onRefreshCatalog: () -> Unit
) {
    val context = LocalContext.current
    val player = remember(context) { ExoPlayer.Builder(context).build() }
    val channelStore = remember(context) { ChannelStore(context) }
    var selectedGroup by remember { mutableStateOf("Todas") }
    var searchText by remember { mutableStateOf("") }
    var selectedChannel by remember { mutableStateOf<TvChannel?>(null) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var favoriteUrls by remember { mutableStateOf(channelStore.favoriteUrls()) }
    var showFavorites by remember { mutableStateOf(false) }
    var lastChannelUrl by remember { mutableStateOf(channelStore.lastChannelUrl()) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                playbackError = "No se pudo reproducir este canal (${error.errorCodeName})."
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    val groups = listOf("Todas") + channels.map { it.group }.distinct().sorted()
    val visibleChannels = channels.filter { channel ->
        (selectedGroup == "Todas" || channel.group == selectedGroup) &&
            (!showFavorites || channel.url in favoriteUrls) &&
            channel.name.contains(searchText, ignoreCase = true)
    }

    fun playChannel(channel: TvChannel) {
        selectedChannel = channel
        playbackError = null
        channelStore.saveLastChannel(channel.url)
        lastChannelUrl = channel.url
        player.setMediaItem(MediaItem.fromUri(channel.url))
        player.prepare()
        player.playWhenReady = true
    }

    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF101820)) {
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Luma TV", style = MaterialTheme.typography.headlineMedium, color = Color(0xFFEAF7F7))
                Text("Tu biblioteca de canales", color = Color(0xFF9FB7BC))
                Button(onClick = onRefreshCatalog, enabled = !catalogLoading, modifier = Modifier.fillMaxWidth()) {
                    Text(if (catalogLoading) "Comprobando señales…" else "Actualizar canales disponibles")
                }
                Button(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
                    Text("Importar lista M3U / M3U8")
                }
                Text(statusMessage, color = Color(0xFFB9D9D9), style = MaterialTheme.typography.bodySmall)

                channels.firstOrNull { it.url == lastChannelUrl }?.let { last ->
                    Button(onClick = { playChannel(last) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Volver al último canal: ${last.name}")
                    }
                }

                selectedChannel?.let { channel ->
                    Text("Reproduciendo: ${channel.name}", color = Color(0xFFEAF7F7),
                        style = MaterialTheme.typography.titleMedium)
                    Button(onClick = {
                        val updated = favoriteUrls.toMutableSet()
                        if (!updated.add(channel.url)) updated.remove(channel.url)
                        channelStore.saveFavorites(updated)
                        favoriteUrls = updated
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (channel.url in favoriteUrls) "★ Quitar de favoritos" else "☆ Añadir a favoritos")
                    }
                    AndroidView(
                        factory = { viewContext ->
                            PlayerView(viewContext).apply {
                                this.player = player
                                useController = true
                            }
                        },
                        update = { it.player = player },
                        modifier = Modifier.fillMaxWidth().height(220.dp)
                    )
                    playbackError?.let {
                        Text(it, color = Color(0xFFFFB4AB), style = MaterialTheme.typography.bodySmall)
                    }
                }

                if (channels.isNotEmpty()) {
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Buscar canal") }
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = !showFavorites && selectedGroup == "Todas",
                                onClick = { selectedGroup = "Todas"; showFavorites = false },
                                label = { Text("Todos") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = showFavorites,
                                onClick = { selectedGroup = "Todas"; showFavorites = true },
                                label = { Text("★ Favoritos") }
                            )
                        }
                        items(groups.filter { it != "Todas" }) { group ->
                            FilterChip(
                                selected = selectedGroup == group,
                                onClick = { selectedGroup = group; showFavorites = false },
                                label = { Text(group) }
                            )
                        }
                    }
                    Text(
                        "${visibleChannels.size} canales",
                        color = Color(0xFF9FB7BC),
                        style = MaterialTheme.typography.labelMedium
                    )
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(visibleChannels, key = { it.url }) { channel ->
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable { playChannel(channel) },
                                border = BorderStroke(1.dp, Color(0xFF29434A))
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        "${if (channel.url in favoriteUrls) "★ " else ""}${channel.name}",
                                        color = Color(0xFF183036),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(channel.group, color = Color(0xFF48636A), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        "La primera prueba es la importación y lectura local. La reproducción se habilita al seleccionar un canal de una lista M3U/M3U8.",
                        color = Color(0xFF9FB7BC),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}
