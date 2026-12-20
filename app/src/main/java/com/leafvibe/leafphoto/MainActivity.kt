package com.leafvibe.leafphoto

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashGuard.install(this)
        setContent { PhotoScreen() }
    }
}

// Ancien format 0.1.0 : "leafphoto" / "photos" = ensemble d'URI. Relu exactement et toujours réécrit.
private fun photoToJson(p: PhotoItem) = JSONObject().apply {
    put("uri", p.uri); put("name", p.name); put("album", p.album); put("favorite", p.favorite)
    put("addedAt", p.addedAt); put("lastViewed", p.lastViewed); put("note", p.note); put("tags", p.tags)
}
private fun photoFromJson(o: JSONObject) = PhotoItem(
    o.optString("uri"), o.optString("name"), o.optString("album", "Toutes mes photos"),
    o.optBoolean("favorite"), o.optLong("addedAt"), o.optLong("lastViewed"), o.optString("note"), o.optString("tags")
)

/** Décodage échantillonné en arrière-plan avec petit cache : la grille reste fluide. */
object ThumbCache {
    private val cache = object : android.util.LruCache<String, Bitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    fun load(context: Context, uri: String, maxSize: Int): Bitmap? {
        val key = "$uri@$maxSize"
        cache.get(key)?.let { return it }
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxSize && bounds.outHeight / (sample * 2) >= maxSize) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = context.contentResolver.openInputStream(Uri.parse(uri))?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
            if (bitmap != null) cache.put(key, bitmap)
            bitmap
        } catch (_: Exception) { null }
    }
}

@Composable
private fun PhotoImage(uri: String, maxSize: Int, modifier: Modifier, crop: Boolean = true) {
    val context = LocalContext.current
    var bitmap by remember(uri, maxSize) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri, maxSize) {
        bitmap = withContext(Dispatchers.IO) { ThumbCache.load(context, uri, maxSize) }
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(bmp.asImageBitmap(), contentDescription = "Photo",
            modifier = modifier, contentScale = if (crop) ContentScale.Crop else ContentScale.Fit)
    } else {
        Box(modifier.background(Color(0xFF3A3A3A))) {
            Text("🖼", modifier = Modifier.padding(12.dp), color = Color.White)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("leafphoto", Context.MODE_PRIVATE) }

    fun loadPhotos(): List<PhotoItem> {
        val detailed = try {
            val arr = JSONArray(prefs.getString("photos_detail", "[]"))
            (0 until arr.length()).map { photoFromJson(arr.getJSONObject(it)) }
        } catch (_: Exception) { emptyList() }
        val legacy = (prefs.getStringSet("photos", emptySet()) ?: emptySet())
            .map { PhotoItem(it, addedAt = 1L) }
        return mergePhotos(detailed, legacy)
    }

    var photos by remember { mutableStateOf(loadPhotos()) }
    var query by remember { mutableStateOf("") }
    var album by remember { mutableStateOf("Toutes") }
    var sort by remember { mutableStateOf("Récentes") }
    var columns by remember { mutableIntStateOf(prefs.getInt("columns", 3)) }
    var selected by remember { mutableStateOf<PhotoItem?>(null) }
    var slideshow by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Tes photos restent dans la galerie du téléphone ; LeafPhoto ne fait que les ranger. La retouche crée une copie.") }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var editName by remember { mutableStateOf("") }
    var editNote by remember { mutableStateOf("") }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark", false)) }
    var colorName by remember { mutableStateOf(prefs.getString("color", "Rose photo") ?: "Rose photo") }
    var showSettings by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var calm by remember { mutableStateOf(prefs.getBoolean("calm", false)) }
    var limit by remember { mutableIntStateOf(90) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var editTags by remember { mutableStateOf("") }
    var slideshowSeconds by remember { mutableIntStateOf(prefs.getInt("slideshowSeconds", 3)) }
    var shuffleShow by remember { mutableStateOf(false) }

    fun save(list: List<PhotoItem>) {
        photos = list
        val arr = JSONArray(); list.forEach { arr.put(photoToJson(it)) }
        prefs.edit()
            .putString("photos_detail", arr.toString())
            .putStringSet("photos", list.map { it.uri }.toSet()) // ancien format conservé
            .apply()
    }
    fun update(uri: String, change: (PhotoItem) -> PhotoItem) {
        val list = photos.map { if (it.uri == uri) change(it) else it }
        save(list); selected = list.firstOrNull { it.uri == uri }
    }

    fun createImageUri(folder: String, prefix: String): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "${prefix}_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/$folder")
        }
        return try { context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) }
        catch (_: Exception) { null }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingUri
        if (success && uri != null) {
            save(mergePhotos(listOf(PhotoItem(uri.toString(), addedAt = System.currentTimeMillis())), photos))
            status = "Photo enregistrée dans Pictures/LeafPhoto et ajoutée à ta bibliothèque."
        } else if (uri != null) {
            try { context.contentResolver.delete(uri, null, null) } catch (_: Exception) { }
        }
        pendingUri = null
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val added = uris.map { uri ->
                try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
                PhotoItem(uri.toString(), addedAt = System.currentTimeMillis(), album = "À trier")
            }
            save(mergePhotos(added, photos))
            status = "${added.size} photo(s) ajoutée(s) dans l'album « À trier » (originaux intacts)."
        }
    }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) try {
            val root = JSONObject().put("app", "LeafPhoto").put("version", 3)
                .put("photos", JSONArray().also { a -> photos.forEach { a.put(photoToJson(it)) } })
            context.contentResolver.openOutputStream(uri)?.use { it.write(root.toString(2).toByteArray()) }
            status = "Export JSON terminé : ${photos.size} photos (rangement seulement, pas les images)."
        } catch (e: Exception) { status = "Export impossible : ${e.message}" }
    }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: "{}"
            val arr = JSONObject(text).optJSONArray("photos") ?: JSONArray()
            val imported = (0 until arr.length()).map { photoFromJson(arr.getJSONObject(it)) }
            save(mergePhotos(photos, imported))
            status = "Import terminé : ${imported.size} photos lues, doublons ignorés."
        } catch (_: Exception) { status = "Fichier JSON invalide." }
    }

    fun retouch(photo: PhotoItem, filter: String, rotation: Float, flip: Boolean) {
        if (busy) return
        busy = true; status = "Retouche en cours (copie)…"
        Thread {
            var message = "Retouche impossible sur cette photo."
            try {
                val source = ThumbCache.load(context, photo.uri, 1600)
                if (source != null) {
                    val matrix = Matrix().apply {
                        if (rotation != 0f) postRotate(rotation)
                        if (flip) postScale(-1f, 1f)
                    }
                    val baseBitmap = when (filter) {
                        "Carré (centre)" -> { val side = minOf(source.width, source.height)
                            Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side) }
                        "Petite copie (partage)" -> { val scale = 1024f / maxOf(source.width, source.height)
                            if (scale < 1f) Bitmap.createScaledBitmap(source, (source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1), true) else source }
                        else -> source
                    }
                    val transformed = Bitmap.createBitmap(baseBitmap, 0, 0, baseBitmap.width, baseBitmap.height, matrix, true)
                    val output = Bitmap.createBitmap(transformed.width, transformed.height, Bitmap.Config.ARGB_8888)
                    val paint = Paint().apply {
                        colorFilter = ColorMatrixColorFilter(ColorMatrix(filterMatrix(filter)))
                    }
                    Canvas(output).drawBitmap(transformed, 0f, 0f, paint)
                    val uri = createImageUri("LeafPhotoRetouche", "LeafPhoto_retouche")
                    if (uri != null) {
                        context.contentResolver.openOutputStream(uri)?.use { output.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            save(mergePhotos(listOf(PhotoItem(uri.toString(), name = displayName(photo) + " ($filter)",
                                album = "Retouchées", addedAt = System.currentTimeMillis())), photos))
                            status = "Copie retouchée créée dans Pictures/LeafPhotoRetouche. L'original n'a pas bougé."
                            busy = false
                        }
                        return@Thread
                    }
                }
            } catch (e: Exception) { message = "Retouche impossible : ${e.message}" }
            android.os.Handler(android.os.Looper.getMainLooper()).post { status = message; busy = false }
        }.start()
    }

    val visibleAll = remember(photos, query, album, sort) { filterPhotos(photos, query, album, sort) }
    LaunchedEffect(query, album, sort, calm) { limit = if (calm) 36 else 90 }
    val visible = visibleAll.take(limit)
    val primary = LeafPalette.firstOrNull { it.first == colorName }?.second ?: Color(0xFFC2547A)

    LaunchedEffect(slideshow, selected?.uri, slideshowSeconds, shuffleShow) {
        if (slideshow && selected != null) {
            delay(slideshowSeconds * 1000L)
            if (slideshow) selected = if (shuffleShow && visibleAll.isNotEmpty())
                visibleAll[Random.nextInt(visibleAll.size)] else nextPhoto(visibleAll, selected!!.uri, 1)
        }
    }

    LeafTheme(primary, dark) {
        Scaffold(topBar = { CenterAlignedTopAppBar(title = { Text("LeafPhoto", fontWeight = FontWeight.Bold) }) }) { pad ->
            LazyColumn(
                Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                item {
                    Text("🖼 Ton espace photo", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("${photos.size} photos • ${photos.count { it.favorite }} favoris • ${duplicateUris(photos).size} doublons possibles • ${photos.map { it.album }.distinct().size} albums. " +
                        "Capture, importe, range, retouche en copie, partage.")
                }
                item { CrashJournalSection(context) }
                item { SearchField(query, { query = it }, "Rechercher une photo, un album, une note…") }
                item { ChipRow(PhotoAlbums, album) { album = it } }
                item {
                    ActionRow(listOf(
                        "📷 Prendre une photo" to {
                            val uri = createImageUri("LeafPhoto", "LeafPhoto")
                            if (uri != null) { pendingUri = uri; camera.launch(uri) }
                            else status = "Impossible de préparer l'enregistrement de la photo."
                        },
                        "＋ Importer des photos" to { picker.launch(arrayOf("image/*")) },
                        "🎲 Photo au hasard" to {
                            val pool = visible.ifEmpty { photos }
                            if (pool.isNotEmpty()) {
                                val pick = pool[Random.nextInt(pool.size)]
                                selected = pick; editName = displayName(pick); editNote = pick.note; editTags = pick.tags
                            } else status = "Ajoute d'abord une photo."
                        },
                        "Exporter JSON" to { exportPicker.launch("LeafPhoto.json") },
                        "Importer JSON" to { importPicker.launch(arrayOf("application/json", "text/*")) },
                        (if (selectionMode) "Quitter la sélection (${selectedUris.size})" else "☑ Sélection multiple") to {
                            selectionMode = !selectionMode; if (!selectionMode) selectedUris = emptySet()
                        },
                        "Réglages" to { showSettings = !showSettings }
                    ))
                }
                if (selectionMode) item {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionTitle("Sélection : ${selectedUris.size} photo(s) — touche les photos pour cocher")
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Button(onClick = {
                                    save(photos.map { if (it.uri in selectedUris) it.copy(favorite = true) else it })
                                    status = "${selectedUris.size} photo(s) mise(s) en favoris."
                                }, enabled = selectedUris.isNotEmpty()) { Text("★ Favoris") }
                                OutlinedButton(onClick = {
                                    try {
                                        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                            type = "image/*"
                                            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(selectedUris.map { Uri.parse(it) }))
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(intent, "Partager les photos"))
                                    } catch (_: Exception) { status = "Partage multiple impossible." }
                                }, enabled = selectedUris.isNotEmpty()) { Text("Partager") }
                                TextButton(onClick = { selectedUris = visible.map { it.uri }.toSet() }) { Text("Tout cocher (vue)") }
                                TextButton(onClick = { selectedUris = emptySet() }) { Text("Décocher") }
                            }
                            Text("Ranger la sélection dans un album :", style = MaterialTheme.typography.bodySmall)
                            ChipRow(PhotoAlbums.drop(4), "") { target ->
                                save(photos.map { if (it.uri in selectedUris) it.copy(album = target) else it })
                                status = "${selectedUris.size} photo(s) rangée(s) dans « $target »."
                            }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChipRow(listOf("Récentes", "Anciennes", "Nom", "Favoris d'abord"), sort) { sort = it }
                    }
                    ChipRow(listOf("2 colonnes", "3 colonnes", "4 colonnes"), "$columns colonnes") {
                        columns = it.substringBefore(' ').toInt(); prefs.edit().putInt("columns", columns).apply()
                    }
                }
                if (showSettings) item {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionTitle("Personnalisation")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = !dark, onClick = { dark = false; prefs.edit().putBoolean("dark", false).apply() }, label = { Text("Clair") })
                                FilterChip(selected = dark, onClick = { dark = true; prefs.edit().putBoolean("dark", true).apply() }, label = { Text("Sombre") })
                            }
                            ChipRow(LeafPalette.map { it.first }, colorName) { colorName = it; prefs.edit().putString("color", it).apply() }
                            CalmChip(calm) { calm = it; prefs.edit().putBoolean("calm", it).apply() }
                            Text("Version 0.3.0 — « Retirer » enlève seulement de LeafPhoto, jamais le fichier de la galerie.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                selected?.let { photo ->
                    item {
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                var scale by remember(photo.uri) { mutableFloatStateOf(1f) }
                                var offset by remember(photo.uri) { mutableStateOf(Offset.Zero) }
                                Text(displayName(photo), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text("${photo.album} • pince pour zoomer, glisse pour déplacer" +
                                    if (photo.addedAt > 1) " • ajoutée le " + java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.FRANCE).format(java.util.Date(photo.addedAt)) else "",
                                    style = MaterialTheme.typography.bodySmall)
                                if (tagList(photo).isNotEmpty()) Text("Étiquettes : " + tagList(photo).joinToString(", "), style = MaterialTheme.typography.bodySmall)
                                Box(Modifier.fillMaxWidth().height(340.dp).background(Color.Black)
                                    .pointerInput(photo.uri) {
                                        detectTransformGestures { _, pan, zoom, _ ->
                                            scale = (scale * zoom).coerceIn(1f, 5f); offset += pan
                                        }
                                    }) {
                                    PhotoImage(photo.uri, 1400,
                                        Modifier.fillMaxSize().graphicsLayer(
                                            scaleX = scale, scaleY = scale,
                                            translationX = offset.x, translationY = offset.y),
                                        crop = false)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    OutlinedButton(onClick = { selected = nextPhoto(visible, photo.uri, -1) }) { Text("◀ Précédente") }
                                    Button(onClick = {
                                        slideshow = !slideshow
                                        status = if (slideshow) "Diaporama lancé ($slideshowSeconds secondes par photo)." else "Diaporama arrêté."
                                    }) { Text(if (slideshow) "Arrêter le diaporama" else "▶ Diaporama") }
                                    OutlinedButton(onClick = { selected = nextPhoto(visible, photo.uri, 1) }) { Text("Suivante ▶") }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = { update(photo.uri) { it.copy(favorite = !it.favorite) } }) {
                                        Text(if (photo.favorite) "★ Favori" else "☆ Favori")
                                    }
                                    TextButton(onClick = {
                                        try {
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = "image/*"; putExtra(Intent.EXTRA_STREAM, Uri.parse(photo.uri))
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(intent, "Partager la photo"))
                                        } catch (_: Exception) { status = "Partage impossible pour cette photo." }
                                    }) { Text("Partager") }
                                    TextButton(onClick = { openExternal(context, photo.uri) }) { Text("Ouvrir à l'extérieur") }
                                    TextButton(onClick = { selected = null; slideshow = false }) { Text("Fermer") }
                                }
                                ChipRow(listOf("2 s", "3 s", "5 s", "8 s"), "$slideshowSeconds s") {
                                    slideshowSeconds = it.substringBefore(' ').toInt()
                                    prefs.edit().putInt("slideshowSeconds", slideshowSeconds).apply()
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    FilterChip(selected = shuffleShow, onClick = { shuffleShow = !shuffleShow }, label = { Text("Diaporama au hasard") })
                                }
                                SectionTitle("Ranger dans un album")
                                ChipRow(PhotoAlbums.drop(4), photo.album) { target ->
                                    update(photo.uri) { it.copy(album = target) }; status = "Photo rangée dans « $target »."
                                }
                                OutlinedTextField(editName, { editName = it }, Modifier.fillMaxWidth(), label = { Text("Nom de la photo") }, singleLine = true)
                                OutlinedTextField(editNote, { editNote = it }, Modifier.fillMaxWidth(), label = { Text("Note personnelle") })
                                OutlinedTextField(editTags, { editTags = it }, Modifier.fillMaxWidth(), label = { Text("Étiquettes (séparées par des virgules)") }, singleLine = true)
                                OutlinedButton(onClick = {
                                    update(photo.uri) { it.copy(name = editName.trim(), note = editNote.trim(), tags = editTags.trim()) }
                                    status = "Nom, note et étiquettes enregistrés."
                                }) { Text("Enregistrer nom et note") }
                                SectionTitle("Retoucher (crée une copie, original intact)")
                                ChipRow(PhotoFilters, "Original") { filter -> retouch(photo, filter, 0f, false) }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    OutlinedButton(onClick = { retouch(photo, "Original", 90f, false) }, enabled = !busy) { Text("Pivoter 90°") }
                                    OutlinedButton(onClick = { retouch(photo, "Original", -90f, false) }, enabled = !busy) { Text("Pivoter -90°") }
                                    OutlinedButton(onClick = { retouch(photo, "Original", 0f, true) }, enabled = !busy) { Text("Miroir") }
                                    OutlinedButton(onClick = { retouch(photo, "Carré (centre)", 0f, false) }, enabled = !busy) { Text("Carré") }
                                    OutlinedButton(onClick = { retouch(photo, "Petite copie (partage)", 0f, false) }, enabled = !busy) { Text("Petite copie") }
                                }
                                TextButton(onClick = {
                                    save(photos.filterNot { it.uri == photo.uri }); selected = null
                                    status = "Photo retirée de LeafPhoto. Le fichier reste dans ta galerie."
                                }) { Text("Retirer de LeafPhoto (fichier conservé)") }
                            }
                        }
                    }
                }
                item { SectionTitle("Bibliothèque (${visible.size} / ${visibleAll.size})") }
                if (visible.isEmpty()) item {
                    Text("Aucune photo dans cette vue. Prends une photo ou importe-en depuis le téléphone.")
                }
                // Grille en rangées recyclées par la liste principale (plus de grille imbriquée : défilement fluide)
                items(visible.chunked(columns), key = { row -> row.joinToString("|") { it.uri } }) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { photo ->
                            ElevatedCard(Modifier.weight(1f).clickable {
                                if (selectionMode) {
                                    selectedUris = if (photo.uri in selectedUris) selectedUris - photo.uri else selectedUris + photo.uri
                                } else {
                                    selected = photo; editName = displayName(photo); editNote = photo.note; editTags = photo.tags
                                    update(photo.uri) { it.copy(lastViewed = System.currentTimeMillis()) }
                                }
                            }) {
                                Column {
                                    PhotoImage(photo.uri, 360, Modifier.fillMaxWidth().height(120.dp))
                                    Text((if (selectionMode && photo.uri in selectedUris) "☑ " else if (photo.favorite) "★ " else "") + displayName(photo),
                                        style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                        modifier = Modifier.padding(6.dp))
                                }
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                item { MoreButton(visible.size, visibleAll.size, calm) { limit += if (calm) 36 else 90 } }
                item { Text(status, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}
