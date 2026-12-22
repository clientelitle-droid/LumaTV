package cl.lumatv.app

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.ui.TrackSelectionDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var channels by mutableStateOf<List<TvChannel>>(emptyList())
    private var selectedChannel by mutableStateOf<TvChannel?>(null)
    private var statusMessage by mutableStateOf("Importa una lista M3U/M3U8 o escribe su contenido manualmente.")
    private lateinit var playlistPicker: androidx.activity.result.ActivityResultLauncher<Array<String>>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        playlistPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) importPlaylist(uri)
        }

        setContent {
            LumaHome(
                channels = channels,
                selectedChannel = selectedChannel,
                statusMessage = statusMessage,
                onImport = { playlistPicker.launch(arrayOf("*/*")) },
                onApplyManual = { text -> loadManualPlaylist(text) },
                onSelectChannel = { selectedChannel = it; statusMessage = "Abriendo canal: " + it.name + "…" },
                onPreviousChannel = {
                    val index = channels.indexOfFirst { it.url == selectedChannel?.url }
                    if (index > 0) selectedChannel = channels[index - 1]
                },
                onNextChannel = {
                    val index = channels.indexOfFirst { it.url == selectedChannel?.url }
                    if (index >= 0 && index < channels.lastIndex) selectedChannel = channels[index + 1]
                }
            )
        }

        // Carga inicial del catálogo configurado para LumaTV.
        loadManualPlaylist("http://167.249.29.107:8000/playlist.m3u8")
    }

    private fun loadManualPlaylist(text: String) {
        statusMessage = "Procesando lista M3U/M3U8…"
        lifecycleScope.launch {
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    val input = text.trim()
                    val playlistText = if (input.startsWith("http://", true) || input.startsWith("https://", true)) {
                        val connection = java.net.URL(input).openConnection() as java.net.HttpURLConnection
                        try {
                            connection.connectTimeout = 15000
                            connection.readTimeout = 20000
                            connection.instanceFollowRedirects = true
                            connection.setRequestProperty("User-Agent", "LumaTV/1.0")
                            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        } finally { connection.disconnect() }
                    } else input
                    withContext(Dispatchers.Default) { M3uParser.parse(playlistText) }
                }
            }
            parsed.onSuccess { result ->
                channels = result
                selectedChannel = null
                statusMessage = if (result.isEmpty()) "No se encontraron canales M3U válidos (#EXTINF)." else "Lista M3U/M3U8 cargada: " + result.size + " canales."
            }.onFailure {
                statusMessage = "No se pudo descargar o leer la lista. Comprueba el enlace y tu conexión."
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
    selectedChannel: TvChannel?,
    statusMessage: String,
    onImport: () -> Unit,
    onApplyManual: (String) -> Unit,
    onSelectChannel: (TvChannel) -> Unit,
    onPreviousChannel: () -> Unit,
    onNextChannel: () -> Unit
) {
    var selectedGroup by remember { mutableStateOf("Todas") }
    var searchText by remember { mutableStateOf("") }
    var showManualEditor by remember { mutableStateOf(false) }
    var manualText by remember { mutableStateOf("") }
    var manualError by remember { mutableStateOf<String?>(null) }
    var isFullscreen by remember { mutableStateOf(false) }
    var showPlayer by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val decorView = remember(context) { (context as? Activity)?.window?.decorView }
    val originalSystemUiFlags = remember(decorView) { decorView?.systemUiVisibility ?: 0 }
    DisposableEffect(decorView) {
        onDispose { decorView?.systemUiVisibility = originalSystemUiFlags }
    }
    SideEffect {
        decorView?.systemUiVisibility = if (isFullscreen) {
            originalSystemUiFlags or
                android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
                android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        } else {
            originalSystemUiFlags
        }
    }

    val groups = listOf("Todas") + channels.map { it.group }.distinct().sorted()
    val visibleChannels = channels.filter { channel ->
        (selectedGroup == "Todas" || channel.group == selectedGroup) &&
            channel.name.contains(searchText, ignoreCase = true)
    }

    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF101820)) {
            Column(
                modifier = Modifier.fillMaxSize().then(if (isFullscreen) Modifier else Modifier.padding(16.dp)),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!isFullscreen) {
                    Text("Luma TV", style = MaterialTheme.typography.headlineMedium, color = Color(0xFFEAF7F7))
                    Text("Tu biblioteca de canales", color = Color(0xFF9FB7BC))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = onImport, modifier = Modifier.weight(1f)) { Text("Importar archivo") }
                        Button(onClick = { showManualEditor = true }, modifier = Modifier.weight(1f)) { Text("Escribir lista") }
                    }
                    Text("Compatible con listas M3U y M3U8", color = Color(0xFF9FB7BC), style = MaterialTheme.typography.bodySmall)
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
                                FilterChip(selected = selectedGroup == group, onClick = { selectedGroup = group }, label = { Text(group) })
                            }
                        }
                        Text("${visibleChannels.size} canales", color = Color(0xFF9FB7BC), style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (showPlayer && selectedChannel != null) {
                    if (!isFullscreen) {
                        TextButton(onClick = { showPlayer = false; isFullscreen = false }) { Text("← Volver a canales") }
                        Text("Reproductor: ${selectedChannel.name}", color = Color(0xFFEAF7F7), style = MaterialTheme.typography.titleMedium)
                    }
                    ChannelPlayer(
                        channel = selectedChannel,
                        modifier = if (isFullscreen) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth().height(220.dp),
                        onAudioTracks = { player -> TrackSelectionDialogBuilder(context, "Pista de audio", player, C.TRACK_TYPE_AUDIO).build().show() },
                        onFullscreenToggle = { isFullscreen = !isFullscreen },
                        onPreviousChannel = onPreviousChannel,
                        onNextChannel = onNextChannel,
                        fullscreen = isFullscreen
                    )
                }
                if (!isFullscreen && channels.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(visibleChannels, key = { it.url }) { channel ->
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable { onSelectChannel(channel); showPlayer = true },
                                border = BorderStroke(1.dp, if (selectedChannel?.url == channel.url) Color(0xFF53D6C5) else Color(0xFF29434A))
                            ) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(channel.name, color = Color(0xFF183036), style = MaterialTheme.typography.titleMedium)
                                    Text(channel.group, color = Color(0xFF48636A), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                } else if (!isFullscreen && channels.isEmpty()) {
                    Text("Importa un archivo o pega el contenido de una lista M3U/M3U8.", color = Color(0xFF9FB7BC), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    if (showManualEditor) {
        AlertDialog(
            onDismissRequest = { showManualEditor = false },
            title = { Text("Editor manual M3U / M3U8") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Pega un enlace directo a una lista .m3u/.m3u8 o pega el contenido completo de la lista.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = manualText,
                        onValueChange = { manualText = it; manualError = null },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 8,
                        maxLines = 14,
                        label = { Text("Contenido de la lista") },
                        placeholder = { Text("#EXTM3U\n#EXTINF:-1,Canal\nhttps://servidor/canal.m3u8") }
                    )
                    manualError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val input = manualText.trim()
                        when {
                            input.isEmpty() -> manualError = "Pega un enlace .m3u/.m3u8 o el contenido de la lista."
                            input.startsWith("http://", true) || input.startsWith("https://", true) -> { onApplyManual(input); showManualEditor = false }
                            !input.contains("#EXTINF", ignoreCase = true) -> manualError = "El contenido no contiene #EXTINF. Si tienes un enlace M3U8, pega la dirección completa."
                            input.lineSequence().none { it.trim().startsWith("http://", true) || it.trim().startsWith("https://", true) || it.trim().startsWith("rtsp://", true) } -> manualError = "Falta la dirección del canal debajo de #EXTINF."
                            else -> { onApplyManual(input); showManualEditor = false }
                        }
                    }
                ) { Text("Cargar lista") }
            },
            dismissButton = {
                TextButton(onClick = { showManualEditor = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun ChannelPlayer(
    channel: TvChannel,
    modifier: Modifier,
    onAudioTracks: (ExoPlayer) -> Unit,
    onFullscreenToggle: () -> Unit,
    onPreviousChannel: () -> Unit,
    onNextChannel: () -> Unit,
    fullscreen: Boolean
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var playbackStatus by remember(channel.url) { mutableStateOf("Conectando con " + channel.name + "…") }
    val ffmpegDiagnostic = remember {
        runCatching {
            val library = Class.forName("androidx.media3.decoder.ffmpeg.FfmpegLibrary")
            library.getMethod("isAvailable").invoke(null) as? Boolean ?: false
        }.fold(
            onSuccess = { available -> if (available) "FFmpeg/JNI disponible" else "FFmpeg presente, JNI no disponible" },
            onFailure = { error -> "FFmpeg no cargó: " + (error.cause?.javaClass?.simpleName ?: error.javaClass.simpleName) }
        )
    }
    val trackSelector = remember(channel.url) {
        DefaultTrackSelector(context).apply {
            setParameters(buildUponParameters().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false))
        }
    }
    var resizeMode by remember(channel.url) {
        mutableStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT)
    }
    val resizeLabel = when (resizeMode) {
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Ampliar"
        AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Estirar"
        else -> "Ajustar"
    }
    val player = remember(channel.url) {
        ExoPlayer.Builder(context)
            .setRenderersFactory(
                DefaultRenderersFactory(context)
                    .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
            )
            .setTrackSelector(trackSelector)
            .build()
            .apply {
                val uri = Uri.parse(channel.url)
                val path = uri.lastPathSegment.orEmpty().lowercase()
                val itemBuilder = MediaItem.Builder().setUri(uri)
                if (path.endsWith(".m3u8")) {
                    itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                }
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    true
                )
                setHandleAudioBecomingNoisy(true)
                volume = 1f
                setMediaItem(itemBuilder.build())
                playWhenReady = true
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        playbackStatus = when (playbackState) {
                            Player.STATE_BUFFERING -> "Conectando / cargando transmisión…"
                            Player.STATE_READY -> if (isPlaying) "Reproduciendo" else "Transmisión lista; pulsa reproducir"
                            Player.STATE_ENDED -> "La transmisión terminó."
                            else -> playbackStatus
                        }
                    }
                    override fun onIsPlayingChanged(isPlayingNow: Boolean) { if (isPlayingNow) playbackStatus = "Reproduciendo" }
                    override fun onTracksChanged(tracks: Tracks) {
                        val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                        val supportedAudio = audioGroups.flatMap { group ->
                            (0 until group.length)
                                .filter { index -> group.isTrackSupported(index) }
                                .map { index -> group to index }
                        }
                        val selectedAudio = audioGroups.any { group ->
                            (0 until group.length).any { index ->
                                group.isTrackSelected(index) && group.isTrackSupported(index)
                            }
                        }

                        // Algunas listas HLS exponen varias pistas, pero el selector puede
                        // quedarse sin una pista activa. En ese caso elegimos español si existe;
                        // si no, la primera pista que el dispositivo declara compatible.
                        if (!selectedAudio) {
                            val preferred = supportedAudio.firstOrNull { (group, index) ->
                                group.getTrackFormat(index).language?.startsWith("es", ignoreCase = true) == true
                            } ?: supportedAudio.firstOrNull()

                            if (preferred != null) {
                                val (group, index) = preferred
                                trackSelector.setParameters(
                                    trackSelector.buildUponParameters()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                        .setOverrideForType(
                                            TrackSelectionOverride(group.mediaTrackGroup, listOf(index))
                                        )
                                        .build()
                                )
                            }
                        }

                        val activeFormats = audioGroups.flatMap { group ->
                            (0 until group.length)
                                .filter { index -> group.isTrackSelected(index) }
                                .map { index -> group.getTrackFormat(index) }
                        }
                        playbackStatus = when {
                            selectedAudio -> {
                                val formats = activeFormats.mapNotNull { format ->
                                    format.label?.takeIf { it.isNotBlank() }
                                        ?: format.codecs?.takeIf { it.isNotBlank() }
                                        ?: format.sampleMimeType
                                }.distinct().joinToString(", ")
                                "Audio activo: " + formats
                            }
                            supportedAudio.isNotEmpty() -> "Pista compatible encontrada; activando audio…"
                            audioGroups.isNotEmpty() -> {
                                val unsupportedFormats = audioGroups.flatMap { group ->
                                    (0 until group.length).map { index -> group.getTrackFormat(index) }
                                }.map { format ->
                                    listOfNotNull(
                                        format.sampleMimeType,
                                        format.codecs,
                                        if (format.channelCount != Format.NO_VALUE) "${format.channelCount} canales" else null,
                                        if (format.sampleRate != Format.NO_VALUE) "${format.sampleRate} Hz" else null
                                    ).joinToString(" / ")
                                }.distinct().joinToString("; ")
                                "Audio no compatible: " + unsupportedFormats.ifBlank { "formato no identificado" }
                            }
                            else -> "La transmisión no ofrece una pista de audio."
                        }
                    }
                    override fun onPlayerError(error: PlaybackException) { playbackStatus = "Error (" + error.errorCodeName + "): " + (error.message ?: "formato o servidor no compatible") }
                })
                prepare()
            }
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(playbackStatus, color = Color(0xFFB9D9D9), style = MaterialTheme.typography.bodySmall)
        Text("Diagnóstico: " + ffmpegDiagnostic, color = Color(0xFF8FAFB5), style = MaterialTheme.typography.labelSmall)
        AndroidView(
            factory = { viewContext ->
                PlayerView(viewContext).also { view ->
                    view.useController = true
                    view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    view.keepScreenOn = true
                    view.player = player
                }
            },
            update = { view ->
                view.player = player
                view.resizeMode = resizeMode
            },
            modifier = Modifier.fillMaxWidth().weight(1f)
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                TextButton(onClick = onPreviousChannel) { Text("◀ Anterior") }
                TextButton(onClick = onNextChannel) { Text("Siguiente ▶") }
                TextButton(onClick = { onAudioTracks(player) }) { Text("Audio") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                TextButton(onClick = {
                    resizeMode = when (resizeMode) {
                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                }) { Text("Escala: $resizeLabel") }
                TextButton(onClick = onFullscreenToggle) {
                    Text(if (fullscreen) "Salir de pantalla completa" else "Pantalla completa")
                }
            }
        }
    }
}
