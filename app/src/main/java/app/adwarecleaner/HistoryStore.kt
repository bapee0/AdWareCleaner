package app.adwarecleaner

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

// Cómo se encontró la app que se eliminó
enum class Source(val label: String) {
    ESCANEO("Escaneo"),   // la detectó el análisis (pestaña Detectar)
    RASTREO("Rastreo"),   // se eligió en la pestaña Rastrear
    MANUAL("Manual"),     // no la detectó el análisis; se eligió a mano entre las del mismo día
}

// Una app que se ha eliminado desde esta herramienta
data class RemovedApp(
    val name: String,
    val packageName: String,
    val risk: Risk,
    val reason: String,
    val removedAt: Long,
    val source: Source = Source.ESCANEO,
)

// Guarda el historial en las preferencias de la app (JSON).
// Ojo: se borra al desinstalar esta app, así que genera el PDF antes.
class HistoryStore(context: Context) {

    private val prefs = context.getSharedPreferences("historial", Context.MODE_PRIVATE)

    fun load(): List<RemovedApp> = read(KEY)

    fun add(item: RemovedApp) = write(KEY, load() + item)

    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    // Desinstalaciones pedidas y aún sin confirmar. Se guardan en disco para no
    // perderlas si Android cierra la app con el diálogo abierto.
    // En estas, removedAt es el momento en que se pidió.
    fun loadRequested(): List<RemovedApp> = read(KEY_REQUESTED)

    fun saveRequested(list: List<RemovedApp>) = write(KEY_REQUESTED, list)

    // Apps marcadas como legítimas con "Conservar". removedAt es el momento de la decisión.
    fun loadKept(): List<RemovedApp> = read(KEY_KEPT)

    fun saveKept(list: List<RemovedApp>) = write(KEY_KEPT, list)

    private fun read(key: String): List<RemovedApp> {
        val arr = runCatching { JSONArray(prefs.getString(key, null) ?: "[]") }.getOrNull() ?: return emptyList()
        // Una entrada estropeada se salta; no se pierde el resto
        return (0 until arr.length()).mapNotNull { i ->
            runCatching {
                val o = arr.getJSONObject(i)
                RemovedApp(
                    name = o.getString("name"),
                    packageName = o.getString("pkg"),
                    risk = Risk.valueOf(o.getString("risk")),
                    reason = o.optString("reason"),
                    removedAt = o.getLong("at"),
                    // Las entradas antiguas no lo guardaban: se asume Escaneo
                    source = runCatching { Source.valueOf(o.optString("src")) }.getOrDefault(Source.ESCANEO),
                )
            }.getOrNull()
        }
    }

    private fun write(key: String, list: List<RemovedApp>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("name", it.name)
                    .put("pkg", it.packageName)
                    .put("risk", it.risk.name)
                    .put("reason", it.reason)
                    .put("at", it.removedAt)
                    .put("src", it.source.name)
            )
        }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    private companion object {
        const val KEY = "items"
        const val KEY_REQUESTED = "requested"
        const val KEY_KEPT = "kept"
    }
}
