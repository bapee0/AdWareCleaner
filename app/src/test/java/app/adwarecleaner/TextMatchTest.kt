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
        listOf("WhatsApp", "Instagram", "Spotify", "Tareq Radio", "Mapas").forEach { assertNull(it, risk(it)) }
    }

    @Test
    fun noSeEsquivaConCaracteresRaros() {
        assertEquals("invisible", Risk.ALTO, risk("Cle\u200Ban Master"))
        assertEquals("cirílico", Risk.ALTO, risk("Сlеаn Master"))
        assertEquals("ancho completo", Risk.ALTO, risk("ＣＬＥＡＮ"))
        assertEquals("tilde combinada", Risk.MEDIO, risk("Esca\u0301ner"))
    }

    @Test
    fun nombreEnBlancoEsRiesgoAlto() {
        listOf("", "   ", "\u200B\u200E", "\u3164").forEach { assertEquals(Risk.ALTO, risk(it)) }
        assertEquals("(sin nombre)", shownName("\u3164 "))
    }

    @Test
    fun mandaElNombreMasPeligroso() {
        assertEquals(Risk.ALTO, classifyNames(listOf("Utils", "Phone Cleaner"))?.first)
        assertEquals(Risk.ALTO, classifyNames(listOf("PDF Tools", "Phone Cleaner"))?.first)
        assertNull(classifyNames(listOf("Utils", "Mi Agenda")))
    }

    @Test
    fun clonesDeAppsDelSistema() {
        val system = mapOf("galeria" to "Galería", "calculadora" to "Calculadora", "playstore" to "Play Store")
        fun clone(vararg n: String) = cloneRisk(n.toList(), system)?.first
        assertEquals(Risk.ALTO, clone("Galería "))
        assertEquals(Risk.ALTO, clone("Utils", "GALERIA"))
        assertEquals(Risk.ALTO, clone("Play Store"))
        assertEquals(Risk.MEDIO, clone("Gallery"))
        assertEquals("nombre común", Risk.MEDIO, clone("Calculadora"))
        assertNull("común en otro idioma", clone("Calculator"))
        assertNull("no hay cámara en este móvil", clone("Camera"))
        assertNull(clone("WhatsApp"))
    }

    @Test
    fun normalizaNombresDeAppsDelSistema() {
        assertEquals("galeria", normalize("Galería "))
        assertEquals("misarchivos", normalize("Mis Archivos"))
    }
}
