package cl.lumatv.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LumaHome() }
    }
}

private val categories = listOf(
    "Nacionales", "Internacionales", "Noticias", "Deportes", "Películas",
    "Series", "Infantiles", "Documentales", "Música", "Favoritos", "Radio"
)

@Composable
private fun LumaHome() {
    var selectedCategory by remember { mutableStateOf("Nacionales") }
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF101820)) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Luma TV", style = MaterialTheme.typography.headlineMedium, color = Color(0xFFEAF7F7))
                Text("Elige una categoría", color = Color(0xFF9FB7BC))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    contentPadding = PaddingValues(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(categories) { category ->
                        CategoryTile(category, selectedCategory == category) { selectedCategory = category }
                    }
                }
                Text("Categoría: $selectedCategory", color = Color(0xFFB9D9D9))
                Text("Importa una lista M3U para comenzar. Reproductor y gestión de canales en desarrollo.",
                    color = Color(0xFF9FB7BC), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun CategoryTile(title: String, selected: Boolean, onSelect: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Card(
        onClick = onSelect,
        modifier = Modifier.fillMaxWidth().focusable().onFocusChanged { focused = it.isFocused },
        border = if (focused || selected) BorderStroke(2.dp, Color(0xFF4DD0C8)) else null
    ) {
        Text(title, modifier = Modifier.padding(horizontal = 12.dp, vertical = 18.dp),
            color = Color(0xFF183036), style = MaterialTheme.typography.labelLarge)
    }
}
