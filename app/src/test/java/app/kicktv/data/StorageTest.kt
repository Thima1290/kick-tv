package app.kicktv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageTest {

    @Test
    fun `favoritar e desfavoritar mantem a ordem`() {
        val fav = FavoritesStore(MemoryStore())
        assertTrue(fav.toggle("a"))
        assertTrue(fav.toggle("b"))
        assertTrue(fav.toggle("c"))
        assertFalse(fav.toggle("b"))
        assertEquals(listOf("a", "c"), fav.all())
        assertTrue(fav.contains("a"))
        assertFalse(fav.contains("b"))
    }

    @Test
    fun `importar ignora repetidos e conta so os novos`() {
        val fav = FavoritesStore(MemoryStore())
        fav.toggle("a")
        assertEquals(2, fav.addAll(listOf("a", "b", "c", "b")))
        assertEquals(listOf("a", "b", "c"), fav.all())
    }

    @Test
    fun `limite de favoritos`() {
        val fav = FavoritesStore(MemoryStore())
        fav.addAll((1..150).map { "canal$it" })
        assertEquals(FavoritesStore.MAX, fav.all().size)
    }

    @Test
    fun `qualidade salva e gira entre as opcoes`() {
        val settings = SettingsStore(MemoryStore())
        assertEquals(Quality.AUTO, settings.quality)
        settings.quality = Quality.P720
        assertEquals(Quality.P720, settings.quality)
        assertEquals(Quality.P480, Quality.P720.next())
        assertEquals(Quality.AUTO, Quality.P360.next())
    }

    @Test
    fun `valor salvo invalido volta para automatica`() {
        val store = MemoryStore()
        store.put("qualidade", "lixo")
        assertEquals(Quality.AUTO, SettingsStore(store).quality)
    }
}
