package app.adwarecleaner

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Estado y lógica. Vive fuera de la Activity para que girar el móvil no pierda
// el análisis ni la app que se está desinstalando.
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val context: Application get() = getApplication()
    private val store = HistoryStore(app)

    var state by mutableStateOf(UiState(history = store.load(), kept = store.loadKept()))
        private set

    // Cola para "Eliminar todas las de riesgo alto"
    private val queue = ArrayDeque<Finding>()

    private var scanJob: Job? = null
    private var traceJob: Job? = null

    init {
        // Por si Android cerró la app a mitad de una desinstalación
        store.loadRequested().forEach { settle(it) }
    }

    fun onResume() {
        state = state.copy(usageAccess = Tracker.hasAccess(context))
        if (state.hasScanned) rescan()
        if (state.usageAccess) refreshTrace()
    }

    // ---------- Análisis ----------

    fun scan() {
        if (state.scanning) return
        state = state.copy(scanning = true)
        runScan(minMillis = 1200)   // que se vea el radar girando un momento
    }

    // Actualiza la lista sin enseñar "Analizando…". Si hay un análisis en marcha,
    // empieza de nuevo para no quedarse con datos viejos.
    private fun rescan() = runScan(minMillis = 0)

    private fun runScan(minMillis: Long) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val result = withContext(Dispatchers.Default) { Scanner.scan(context) }
            delay(minMillis)
            // Las conservadas no cuentan como sospechosas; si ya no están, se olvidan
            val found = result.findings.map { it.packageName }.toSet()
            val kept = store.loadKept().filter { it.packageName in found }
            store.saveKept(kept)
            val keptPackages = kept.map { it.packageName }.toSet()
            state = state.copy(
                findings = result.findings.filter { it.packageName !in keptPackages },
                kept = kept,
                scannedCount = result.scannedCount,
                others = result.others,
                lastScan = System.currentTimeMillis(),
                hasScanned = true,
                scanning = false,
            )
        }
    }

    // ---------- Conservar ----------

    fun keep(f: Finding) {
        val item = RemovedApp(f.name, f.packageName, f.risk, f.reason, System.currentTimeMillis())
        val kept = store.loadKept().filter { it.packageName != f.packageName } + item
        store.saveKept(kept)
        state = state.copy(kept = kept, findings = state.findings.filter { it.packageName != f.packageName })
    }

    fun undoKeep(pkg: String) {
        val kept = store.loadKept().filter { it.packageName != pkg }
        store.saveKept(kept)
        state = state.copy(kept = kept)
        rescan()
    }

    // ---------- Rastreo ----------

    fun setTraceMinutes(minutes: Int) {
        state = state.copy(traceMinutes = minutes)
        refreshTrace()
    }

    fun refreshTrace() {
        if (!state.usageAccess) return
        // Cancela la consulta anterior: si cambias de intervalo, manda el último
        traceJob?.cancel()
        state = state.copy(traceLoading = true)
        val minutes = state.traceMinutes
        traceJob = viewModelScope.launch {
            val (entries, overlays) = withContext(Dispatchers.Default) {
                val entries = runCatching { Tracker.recent(context, minutes) }.getOrDefault(emptyList())
                val overlays = runCatching { Tracker.overlayApps(context) }.getOrDefault(emptyList())
                entries to overlays
            }
            state = state.copy(trace = entries, overlays = overlays, traceLoading = false)
        }
    }

    // ---------- Desinstalar ----------
    // Estas funciones devuelven el paquete cuyo diálogo hay que abrir (o null).

    fun requestOne(f: Finding, source: Source): String {
        queue.clear()
        return request(f, source)
    }

    fun requestAllHigh(): String? {
        queue.clear()
        queue.addAll(state.findings.filter { it.risk == Risk.ALTO })
        return next()
    }

    // El diálogo de Android se ha cerrado, con o sin borrado
    fun onUninstallClosed(): String? {
        store.loadRequested().lastOrNull()?.let { settle(it) }
        return next()
    }

    private fun next(): String? = queue.removeFirstOrNull()?.let { request(it, Source.ESCANEO) }

    private fun request(f: Finding, source: Source): String {
        val item = RemovedApp(f.name, f.packageName, f.risk, f.reason, System.currentTimeMillis(), source)
        store.saveRequested(store.loadRequested().filter { it.packageName != f.packageName } + item)
        return f.packageName
    }

    // Android puede tardar un poco en terminar de desinstalar: se espera hasta 10 s
    // y solo se apunta en el historial cuando la app ya no está.
    private fun settle(item: RemovedApp) {
        viewModelScope.launch {
            repeat(40) {
                if (item !in store.loadRequested()) return@launch   // ya resuelta, o pedida otra vez
                if (!Scanner.isInstalled(context, item.packageName)) {
                    store.saveRequested(store.loadRequested() - item)
                    store.add(item.copy(removedAt = System.currentTimeMillis()))
                    val kept = store.loadKept().filter { it.packageName != item.packageName }
                    store.saveKept(kept)
                    state = state.copy(
                        history = store.load(),
                        kept = kept,
                        findings = state.findings.filter { it.packageName != item.packageName },
                        others = state.others.filter { it.packageName != item.packageName },
                        trace = state.trace.filter { it.packageName != item.packageName },
                        overlays = state.overlays.filter { it.packageName != item.packageName },
                    )
                    if (state.hasScanned) rescan()
                    return@launch
                }
                delay(250)
            }
            store.saveRequested(store.loadRequested() - item)   // cancelada
        }
    }

    // ---------- Historial e informe ----------

    fun clearHistory() {
        store.clear()
        state = state.copy(history = emptyList())
    }

    fun writePdf(uri: Uri, client: String, notes: String) {
        val data = ReportData(client, notes, state.history, state.findings, state.kept, state.hasScanned)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { PdfReport.write(context, uri, data) } }
            val message = result.exceptionOrNull()?.let { "Error al generar el PDF: ${it.message}" } ?: "Informe guardado"
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
}
