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

// Nombre para enseñar en pantalla y en el informe
internal fun shownName(name: String): String = if (fold(name).isEmpty()) "(sin nombre)" else name.trim()

// Una app puede tener un nombre en Ajustes y otro distinto en su icono: se miran todos
// y manda el de más riesgo. Devuelve (riesgo, motivo), o null si no coincide nada.
internal fun classifyNames(names: List<String>): Pair<Risk, String>? =
    names.mapNotNull { classifyName(it) }.minByOrNull { it.first }

internal fun classifyName(name: String): Pair<Risk, String>? {
    val n = fold(name)
    if (n.isEmpty()) return Risk.ALTO to "Tiene el nombre en blanco"

    Patterns.NAME_PREFIXES.firstOrNull { n.startsWith(fold(it)) }
        ?.let { return Risk.ALTO to "El nombre empieza por \"$it\"" }

    Patterns.HIGH.firstOrNull { n.contains(fold(it)) }
        ?.let { return Risk.ALTO to "Coincide con \"$it\"" }

    Patterns.MEDIUM.firstOrNull { n.contains(fold(it)) }
        ?.let { return Risk.MEDIO to "Categoría habitual de adware: \"$it\"" }

    return null
}

// Nombre normalizado -> nombre del grupo de equivalencias
private val SYNONYM_GROUP: Map<String, String> =
    Patterns.SYSTEM_APP_SYNONYMS.flatMap { group -> group.map { it to group.first() } }.toMap()

// ¿Se llama como una app del sistema? No mira firmas: de eso se encarga Inspector.
//  - Mismo nombre (Galería = Galería): riesgo alto.
//  - Equivalente en otro idioma (Gallery ~ Galería): revisar.
//  - Nombres muy comunes (Calculadora, Notas...): revisar, y solo si es el mismo nombre,
//    porque hay apps legítimas que se llaman así.
// systemNames: nombre normalizado -> nombre tal cual se ve.
internal fun cloneRisk(names: List<String>, systemNames: Map<String, String>): Pair<Risk, String>? =
    names.map { normalize(it) }.filter { it.length >= 3 }.distinct().mapNotNull { n ->
        val group = SYNONYM_GROUP[n]
        val common = group in Patterns.COMMON_SYSTEM_NAMES
        val exact = systemNames[n]
        when {
            exact != null && common -> Risk.MEDIO to "Se llama igual que una app del sistema: \"$exact\""
            exact != null -> Risk.ALTO to "Imita a una app del sistema: \"$exact\""
            group == null || common -> null
            else -> systemNames.entries.firstOrNull { SYNONYM_GROUP[it.key] == group }
                ?.let { Risk.MEDIO to "Nombre parecido a una app del sistema: \"${it.value}\"" }
        }
    }.minByOrNull { it.first }
