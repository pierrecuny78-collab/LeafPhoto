package com.leafvibe.leafphoto

import android.content.ContentValues
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

private val LeafGreen = Color(0xFF28734A)
private val LeafBrown = Color(0xFF9A704B)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LeafPhotoScreen() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LeafPhotoScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("leafphoto", 0) }
    var photos by remember { mutableStateOf(prefs.getStringSet("photos", emptySet())?.toList()?.reversed() ?: emptyList()) }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var tab by remember { mutableIntStateOf(0) }

    fun createImageUri(): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "LeafPhoto_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LeafPhoto")
        }
        return context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingUri
        if (success && uri != null) {
            photos = (listOf(uri.toString()) + photos).distinct()
            prefs.edit().putStringSet("photos", photos.toSet()).apply()
        } else if (uri != null) {
            context.contentResolver.delete(uri, null, null)
        }
        pendingUri = null
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = LeafGreen, secondary = LeafBrown)) {
        Scaffold(
            topBar = { CenterAlignedTopAppBar(title = { Text("LeafPhoto") }) },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = {
                        val uri = createImageUri()
                        if (uri != null) {
                            pendingUri = uri
                            camera.launch(uri)
                        }
                    },
                    containerColor = LeafGreen,
                    contentColor = Color.White,
                    text = { Text("Prendre une photo") }
                )
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Ton espace photo", style = MaterialTheme.typography.headlineSmall)
                Text("Capture avec l’application appareil photo du téléphone, puis retrouve tes images ici.")
                TabRow(selectedTabIndex = tab) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Bibliothèque") })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("À découvrir") })
                }
                if (tab == 0) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${photos.size} photo(s)", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { photos = emptyList(); prefs.edit().remove("photos").apply() }, enabled = photos.isNotEmpty()) { Text("Vider la liste") }
                    }
                    if (photos.isEmpty()) {
                        Text("Aucune photo pour le moment. Utilise « Prendre une photo » pour commencer.")
                    } else {
                        LazyVerticalGrid(columns = GridCells.Adaptive(140.dp), modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(photos, key = { it }) { item ->
                                ElevatedCard {
                                    Column {
                                        AsyncImage(model = Uri.parse(item), contentDescription = "Photo LeafPhoto", modifier = Modifier.fillMaxWidth().height(150.dp), contentScale = ContentScale.Crop)
                                        TextButton(onClick = {
                                            photos = photos.filterNot { it == item }
                                            prefs.edit().putStringSet("photos", photos.toSet()).apply()
                                        }, modifier = Modifier.fillMaxWidth()) { Text("Retirer de LeafPhoto") }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text("Prochaines améliorations", style = MaterialTheme.typography.titleMedium)
                    Text("• Appareil photo intégré avec aperçu\n• Albums et dossiers personnalisés\n• Favoris et recherche\n• Recadrage, rotation et filtres\n• Export et partage")
                    Text("Les photos capturées sont enregistrées dans Pictures/LeafPhoto et restent accessibles dans la galerie du téléphone.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
