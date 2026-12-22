package cl.lumatv.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var channels by mutableStateOf<List<TvChannel>>(emptyList())
    private var statusMessage by mutableStateOf("Preparando catálogo Wiwy…")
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
                onRefresh = { loadWiwyCatalog() },
                onImport = { playlistPicker.launch(arrayOf("*/*")) },
                onApplyManual = { text -> loadManualPlaylist(text) }
            )
        }
        loadWiwyCatalog()
    }

    private fun loadWiwyCatalog() {
        statusMessage = "Conectando con el catálogo Wiwy Chile…"
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { WiwyCatalogSource.loadDefault() }
            }
            result.onSuccess { loaded ->
                channels = loaded
                statusMessage = if (loaded.isEmpty()) {
                    "La configuración Wiwy respondió, pero no se encontraron canales reconocibles."
                } else {
                    "Catálogo Wiwy cargado: ${loaded.size} canales en ${loaded.map { it.group }.distinct().size} categorías."
                }
            }.onFailure { error ->
                statusMessage = "No se pudo cargar el catálogo Wiwy: ${error.message ?: "error de conexión"}. Puedes reintentar la carga Wiwy o importar una lista en español."
            }
        }
    }

    private fun loadManualPlaylist(input: String) {
        statusMessage = "Leyendo lista M3U/M3U8…"
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { WiwyCatalogSource.loadFromInput(input) }
            }
            result.onSuccess { loaded ->
                channels = loaded
                statusMessage = if (loaded.isEmpty()) {
                    "La fuente no contiene canales reconocibles."
                } else {
                    "Lista cargada: ${loaded.size} canales en ${loaded.map { it.group }.distinct().size} categorías."
                }
            }.onFailure { error ->
                statusMessage = "No se pudo leer la lista: ${error.message ?: "formato no compatible"}."
            }
        }
    }

    private fun importPlaylist(uri: Uri) {
        statusMessage = "Leyendo archivo…"
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                        M3uParser.parse(reader.readText(), spanishOnly = true)
                    } ?: emptyList()
                }
            }
            result.onSuccess { loaded ->
                channels = loaded
                statusMessage = if (loaded.isEmpty()) {
                    "No se encontraron canales M3U válidos."
                } else {
                    "Archivo cargado: ${loaded.size} canales."
                }
            }.onFailure {
                statusMessage = "No se pudo leer el archivo seleccionado."
            }
        }
    }
}

@Composable
private fun LumaHome(
    channels: List<TvChannel>,
    statusMessage: String,
    onRefresh: () -> Unit,
    onImport: () -> Unit,
    onApplyManual: (String) -> Unit
) {
    var selectedGroup by remember { mutableStateOf("Todas") }
    var searchText by remember { mutableStateOf("") }
    var showManualEditor by remember { mutableStateOf(false) }
    var manualText by remember { mutableStateOf("") }
    var manualError by remember { mutableStateOf<String?>(null) }
    var selectedChannel by remember { mutableStateOf<TvChannel?>(null) }
    val context = LocalContext.current

    val categoryNames = channels.map { it.group.ifBlank { "Sin categoría" } }.distinct().sorted()
    val groups = listOf("Todas") + categoryNames
    val visibleChannels = channels.filter { channel ->
        (selectedGroup == "Todas" || channel.group == selectedGroup) &&
            (searchText.isBlank() ||
                channel.name.contains(searchText, ignoreCase = true) ||
                channel.group.contains(searchText, ignoreCase = true))
    }

    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF07151C)) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("LUMA TV", color = Color(0xFFE9FAF7), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("CATÁLOGO WIWY · CHILE", color = Color(0xFF66D8C8), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = onRefresh) { Text("Actualizar", color = Color(0xFF7BE0D2)) }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onImport, modifier = Modifier.weight(1f)) { Text("Importar") }
                    Button(onClick = { showManualEditor = true }, modifier = Modifier.weight(1f)) { Text("Lista manual") }
                }

                Text(statusMessage, color = Color(0xFFAAC5C9), style = MaterialTheme.typography.bodySmall)

                if (channels.isNotEmpty()) {
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Buscar canal o categoría") }
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(groups) { group ->
                            val count = if (group == "Todas") channels.size else channels.count { it.group == group }
                            FilterChip(
                                selected = selectedGroup == group,
                                onClick = { selectedGroup = group },
                                label = { Text(if (group == "Todas") "Todas · $count" else "$group · $count") }
                            )
                        }
                    }
                    Text(
                        "${visibleChannels.size} canales  ·  ${categoryNames.size} categorías",
                        color = Color(0xFF8EAEB4),
                        style = MaterialTheme.typography.labelMedium
                    )
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(visibleChannels, key = { it.url }) { channel ->
                            ChannelCatalogCard(channel = channel, onClick = { selectedChannel = channel })
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "El catálogo aparecerá aquí cuando se conecte la fuente Wiwy.\n\nPuedes reintentar o importar una lista.",
                            color = Color(0xFFAAC5C9),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }

    selectedChannel?.let { channel ->
        AlertDialog(
            onDismissRequest = { selectedChannel = null },
            title = { Text(channel.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Categoría: ${channel.group}")
                    channel.tvgId?.let { Text("ID de guía: $it") }
                    channel.language?.let { Text("Idioma: $it") }
                    Text("Dirección de transmisión disponible", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("URL de canal", channel.url))
                    selectedChannel = null
                }) { Text("Copiar enlace") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, channel.url)
                        }
                        context.startActivity(Intent.createChooser(intent, "Compartir canal"))
                    }) { Text("Compartir") }
                    TextButton(onClick = { selectedChannel = null }) { Text("Cerrar") }
                }
            }
        )
    }

    if (showManualEditor) {
        AlertDialog(
            onDismissRequest = { showManualEditor = false },
            title = { Text("Añadir fuente M3U / M3U8") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Pega un enlace o contenido M3U. Se conservarán las categorías y solo los canales en español/castellano.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = manualText,
                        onValueChange = { manualText = it; manualError = null },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 7,
                        maxLines = 12,
                        label = { Text("Enlace o contenido M3U") },
                        placeholder = { Text("#EXTM3U\n#EXTINF:-1 group-title=\"Noticias\",Canal\nhttps://servidor/canal.m3u8") }
                    )
                    manualError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val input = manualText.trim()
                    when {
                        input.isEmpty() -> manualError = "Pega un enlace o contenido de lista."
                        input.startsWith("http://", true) || input.startsWith("https://", true) -> {
                            onApplyManual(input)
                            showManualEditor = false
                        }
                        !input.contains("#EXTINF", ignoreCase = true) && !input.startsWith("{") && !input.startsWith("[") ->
                            manualError = "El contenido no parece una lista M3U ni una configuración JSON."
                        else -> {
                            onApplyManual(input)
                            showManualEditor = false
                        }
                    }
                }) { Text("Cargar") }
            },
            dismissButton = {
                TextButton(onClick = { showManualEditor = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun ChannelCatalogCard(channel: TvChannel, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0xFF1D4850)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF10252D))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!channel.logoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = channel.logoUrl,
                    contentDescription = "Logo de ${channel.name}",
                    modifier = Modifier.size(54.dp),
                    contentScale = ContentScale.Fit
                )
            } else {
                Box(
                    modifier = Modifier.size(54.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(color = Color(0xFF1B414A), shape = RoundedCornerShape(12.dp)) {
                        Box(
                            modifier = Modifier.size(54.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                channel.name.take(1).uppercase(),
                                color = Color(0xFF7BE0D2),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(channel.name, color = Color(0xFFE9FAF7), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(channel.group, color = Color(0xFF83AEB4), style = MaterialTheme.typography.bodySmall)
            }
            Text("›", color = Color(0xFF66D8C8), style = MaterialTheme.typography.headlineSmall)
        }
    }
}
