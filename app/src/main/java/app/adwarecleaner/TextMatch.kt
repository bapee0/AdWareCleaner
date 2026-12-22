package app.adwarecleaner

import java.text.Normalizer

// Comparación de nombres. Kotlin puro, sin Android, para poder probarlo con tests.

private val MARKS = Regex("\\p{Mn}+")

// Caracteres invisibles que se pueden colar en medio de una palabra
private val INVISIBLE = Regex("[\\p{Cf}\\u115F\\u1160\\u3164\\uFFA0]+")

// Letras cirílicas y griegas que se ven igual que las latinas
private val LOOKALIKES = mapOf(
    'а' to 'a', 'в' to 'b', 'с' to 'c', 'е' to 'e', 'н' to 'h', 'і' to 'i', 'ј' to 'j',
    'к' to 'k', 'м' to 'm', 'о' to 'o', 'р' to 'p', 'ѕ' to 's', 'т' to 't', 'х' to 'x', 'у' to 'y',
    'α' to 'a', 'ε' to 'e', 'ι' to 'i', 'κ' to 'k', 'ν' to 'v', 'ο' to 'o', 'ρ' to 'p', 'τ' to 't',
)

// Minúsculas, sin tildes, sin caracteres invisibles y con las letras "disfrazadas" corregidas.
// Conserva los espacios para no juntar palabras ("Tareq Radio" no debe contener "qr").
internal fun fold(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFKD)
        .replace(MARKS, "")
        .replace(INVISIBLE, "")
        .lowercase()
        .map { LOOKALIKES[it] ?: it }
        .joinToString("")
        .trim()

// Además quita espacios y símbolos: "Mis Archivos" -> "misarchivos"
internal fun normalize(s: String): String = fold(s).filter { it.isLetterOrDigit() }

// Devuelve (riesgo, motivo) según el nombre visible, o null si no coincide nada.
internal fun classifyName(name: String): Pair<Risk, String>? {
    val n = fold(name)

    Patterns.NAME_PREFIXES.firstOrNull { n.startsWith(fold(it)) }
        ?.let { return Risk.ALTO to "El nombre empieza por \"$it\"" }

    Patterns.HIGH.firstOrNull { n.contains(fold(it)) }
        ?.let { return Risk.ALTO to "Coincide con \"$it\"" }

    Patterns.MEDIUM.firstOrNull { n.contains(fold(it)) }
        ?.let { return Risk.MEDIO to "Categoría habitual de adware: \"$it\"" }

    return null
}
