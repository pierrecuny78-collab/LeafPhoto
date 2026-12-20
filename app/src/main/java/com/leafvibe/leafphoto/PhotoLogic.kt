package com.leafvibe.leafphoto

data class PhotoItem(
    val uri: String, val name: String = "", val album: String = "Toutes mes photos",
    val favorite: Boolean = false, val addedAt: Long = 0L, val lastViewed: Long = 0L,
    val note: String = "", val tags: String = ""
)

val PhotoAlbums = listOf("Toutes", "Favoris", "Récents", "Doublons possibles", "Toutes mes photos", "Famille", "Voyages",
    "Nature", "Animaux", "Repas", "Travail", "Maison", "Sport", "Anniversaires", "Documents", "Art", "Nuit", "Captures", "Retouchées", "À trier")

val PhotoFilters = listOf("Original", "Noir et blanc", "Sépia", "Chaud", "Froid", "Contraste", "Négatif",
    "Vintage", "Doux", "Éclatant", "Bleu nuit", "Rosé", "Plus clair", "Plus sombre")

fun displayName(photo: PhotoItem): String =
    photo.name.ifBlank { photo.uri.substringAfterLast('/').substringBeforeLast('.').ifBlank { "Photo" } }

fun filterPhotos(photos: List<PhotoItem>, query: String, album: String, sort: String): List<PhotoItem> {
    val filtered = photos.filter { photo ->
        val inAlbum = when (album) {
            "Toutes" -> true
            "Favoris" -> photo.favorite
            "Récents" -> photo.lastViewed > 0
            "Doublons possibles" -> photo.uri in duplicateUris(photos)
            else -> photo.album == album
        }
        inAlbum && matchesQuery(query, displayName(photo), photo.album, photo.note, photo.tags)
    }
    return when (sort) {
        "Nom" -> filtered.sortedBy { normalizeText(displayName(it)) }
        "Anciennes" -> filtered.sortedBy { it.addedAt }
        "Favoris d'abord" -> filtered.sortedWith(compareByDescending<PhotoItem> { it.favorite }.thenByDescending { it.addedAt })
        else -> filtered.sortedByDescending { maxOf(it.addedAt, it.lastViewed) }
    }
}

fun mergePhotos(existing: List<PhotoItem>, incoming: List<PhotoItem>): List<PhotoItem> {
    val byUri = existing.associateBy { it.uri }.toMutableMap()
    incoming.forEach { photo -> if (photo.uri.isNotBlank() && photo.uri !in byUri) byUri[photo.uri] = photo }
    return byUri.values.toList()
}

/** Matrice couleur 4x5 du filtre choisi (retouche appliquée à une copie, jamais à l'original). */
fun filterMatrix(filter: String): FloatArray = when (filter) {
    "Noir et blanc" -> floatArrayOf(
        0.33f, 0.59f, 0.11f, 0f, 0f, 0.33f, 0.59f, 0.11f, 0f, 0f,
        0.33f, 0.59f, 0.11f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
    "Sépia" -> floatArrayOf(
        0.39f, 0.77f, 0.19f, 0f, 0f, 0.35f, 0.69f, 0.17f, 0f, 0f,
        0.27f, 0.53f, 0.13f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
    "Chaud" -> floatArrayOf(
        1.15f, 0f, 0f, 0f, 10f, 0f, 1.02f, 0f, 0f, 0f,
        0f, 0f, 0.85f, 0f, -10f, 0f, 0f, 0f, 1f, 0f)
    "Froid" -> floatArrayOf(
        0.85f, 0f, 0f, 0f, -10f, 0f, 1.0f, 0f, 0f, 0f,
        0f, 0f, 1.18f, 0f, 12f, 0f, 0f, 0f, 1f, 0f)
    "Contraste" -> floatArrayOf(
        1.25f, 0f, 0f, 0f, -32f, 0f, 1.25f, 0f, 0f, -32f,
        0f, 0f, 1.25f, 0f, -32f, 0f, 0f, 0f, 1f, 0f)
    "Négatif" -> floatArrayOf(
        -1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f,
        0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f)
    "Vintage" -> floatArrayOf(
        0.9f, 0.25f, 0.05f, 0f, 12f, 0.2f, 0.85f, 0.1f, 0f, 8f,
        0.1f, 0.25f, 0.75f, 0f, -6f, 0f, 0f, 0f, 1f, 0f)
    "Doux" -> floatArrayOf(
        0.92f, 0f, 0f, 0f, 18f, 0f, 0.92f, 0f, 0f, 18f,
        0f, 0f, 0.92f, 0f, 18f, 0f, 0f, 0f, 1f, 0f)
    "Éclatant" -> floatArrayOf(
        1.35f, -0.15f, 0f, 0f, -18f, -0.1f, 1.3f, -0.1f, 0f, -14f,
        0f, -0.15f, 1.35f, 0f, -18f, 0f, 0f, 0f, 1f, 0f)
    "Bleu nuit" -> floatArrayOf(
        0.55f, 0f, 0.1f, 0f, -12f, 0f, 0.7f, 0.15f, 0f, -8f,
        0f, 0.1f, 1.25f, 0f, 14f, 0f, 0f, 0f, 1f, 0f)
    "Rosé" -> floatArrayOf(
        1.18f, 0.05f, 0f, 0f, 14f, 0f, 0.88f, 0.05f, 0f, 6f,
        0f, 0.05f, 0.95f, 0f, 10f, 0f, 0f, 0f, 1f, 0f)
    "Plus clair" -> floatArrayOf(
        1.08f, 0f, 0f, 0f, 34f, 0f, 1.08f, 0f, 0f, 34f,
        0f, 0f, 1.08f, 0f, 34f, 0f, 0f, 0f, 1f, 0f)
    "Plus sombre" -> floatArrayOf(
        0.82f, 0f, 0f, 0f, -18f, 0f, 0.82f, 0f, 0f, -18f,
        0f, 0f, 0.82f, 0f, -18f, 0f, 0f, 0f, 1f, 0f)
    else -> floatArrayOf(
        1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
}

fun nextPhoto(photos: List<PhotoItem>, currentUri: String, step: Int): PhotoItem? {
    if (photos.isEmpty()) return null
    val idx = photos.indexOfFirst { it.uri == currentUri }
    if (idx < 0) return photos.first()
    return photos[(idx + step).mod(photos.size)]
}

/** Mêmes noms d'affichage = doublons possibles (on ne supprime jamais tout seul). */
fun duplicateUris(photos: List<PhotoItem>): Set<String> =
    photos.groupBy { normalizeText(displayName(it)) }
        .filterValues { it.size > 1 }.values.flatten().map { it.uri }.toSet()

fun albumCounts(photos: List<PhotoItem>): Map<String, Int> =
    photos.groupingBy { it.album }.eachCount()

fun tagList(photo: PhotoItem): List<String> =
    photo.tags.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
