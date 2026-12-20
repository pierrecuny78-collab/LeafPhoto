package com.leafvibe.leafphoto
import org.junit.Assert.*
import org.junit.Test
class PhotoLogicTest {
 private val photos = listOf(
   PhotoItem("u1","Chat","Animaux",favorite = true,addedAt = 10),
   PhotoItem("u2","Plage","Voyages",addedAt = 30,lastViewed = 99),
   PhotoItem("u3","Gâteau","Repas",addedAt = 20))
 @Test fun filterAlbums() { assertEquals(1, filterPhotos(photos,"","Favoris","Récentes").size)
   assertEquals(1, filterPhotos(photos,"","Récents","Récentes").size)
   assertEquals("u2", filterPhotos(photos,"plage voyage","Toutes","Nom").first().uri) }
 @Test fun sortAndMerge() { assertEquals(listOf("u1","u3","u2"), filterPhotos(photos,"","Toutes","Anciennes").map { it.uri })
   assertEquals(3, mergePhotos(photos, photos).size) }
 @Test fun filters() { PhotoFilters.forEach { assertEquals(20, filterMatrix(it).size) }
   assertTrue(filterMatrix("Négatif")[0] < 0) }
 @Test fun navigationWraps() { assertEquals("u1", nextPhoto(photos,"u3",1)?.uri); assertEquals("u3", nextPhoto(photos,"u1",-1)?.uri) }
 @Test fun displayNames() { assertEquals("Chat", displayName(photos[0]))
   assertEquals("IMG_42", displayName(PhotoItem("content://media/IMG_42.jpg"))) }

 @Test fun tagsDuplicatesAlbums() {
   val list = listOf(PhotoItem("a","Chat","Animaux",tags="mignon, maison"), PhotoItem("b","chat","Famille"), PhotoItem("c","Plage","Voyages"))
   assertEquals(setOf("a","b"), duplicateUris(list))
   assertEquals(2, filterPhotos(list,"","Doublons possibles","Nom").size)
   assertEquals(1, filterPhotos(list,"mignon","Toutes","Nom").size)
   assertEquals(listOf("mignon","maison"), tagList(list[0]))
   assertEquals(1, albumCounts(list)["Voyages"])
   assertEquals(14, PhotoFilters.size); PhotoFilters.forEach { assertEquals(20, filterMatrix(it).size) } }
}
