package app.adwarecleaner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextMatchTest {

    private fun risk(name: String) = classifyName(name)?.first

    @Test
    fun limpiadoresSonRiesgoAlto() {
        listOf("Super Cleaner", "CleanBoost", "Phone Boost", "Limpiador Pro", "#Fast Tool", " #Tool")
            .forEach { assertEquals(it, Risk.ALTO, risk(it)) }
    }

    @Test
    fun appsDelPrimerClienteSalenEnRevisar() {
        listOf("Escáner QR", "PDF Editor", "Swift All Reader", "File Recovery", "Lector de documentos")
            .forEach { assertEquals(it, Risk.MEDIO, risk(it)) }
    }

    @Test
    fun appsNormalesNoSalen() {
        listOf("WhatsApp", "Instagram", "Spotify", "Tareq Radio", "Mapas", "").forEach { assertNull(it, risk(it)) }
    }

    @Test
    fun noSeEsquivaConCaracteresRaros() {
        assertEquals("invisible", Risk.ALTO, risk("Cle\u200Ban Master"))
        assertEquals("cirílico", Risk.ALTO, risk("Сlеаn Master"))
        assertEquals("ancho completo", Risk.ALTO, risk("ＣＬＥＡＮ"))
        assertEquals("tilde combinada", Risk.MEDIO, risk("Esca\u0301ner"))
    }

    @Test
    fun normalizaNombresDeAppsDelSistema() {
        assertEquals("galeria", normalize("Galería "))
        assertEquals("misarchivos", normalize("Mis Archivos"))
    }
}
