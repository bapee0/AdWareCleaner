package app.adwarecleaner

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import java.security.MessageDigest

// Una app sospechosa encontrada en el escaneo
data class Finding(
    val name: String,
    val packageName: String,
    val risk: Risk,
    val reason: String,
    val installedAt: Long,
    val tags: List<String> = emptyList(),   // información extra, NO cambia el riesgo
)

// App de usuario que NO es sospechosa. Se usa para enseñar qué más se instaló
// el mismo día que el adware (suele llegar en cadena).
data class OtherApp(val name: String, val packageName: String, val installedAt: Long)

data class ScanResult(
    val findings: List<Finding>,
    val scannedCount: Int,
    val others: List<OtherApp> = emptyList(),
)

object Scanner {

    fun scan(context: Context): ScanResult {
        val pm = context.packageManager
        val inspector = Inspector(context)
        val userApps = pm.getInstalledApplications(0)
            .filter { !inspector.isSystem(it) && it.packageName != context.packageName }
        val findings = userApps
            .mapNotNull { inspector.inspect(it) }
            .sortedWith(compareBy<Finding> { it.risk }.thenBy { it.name.lowercase() })

        val flagged = findings.map { it.packageName }.toSet()
        val others = userApps
            .filter { it.packageName !in flagged && it.packageName !in Patterns.SAFE_PACKAGES }
            .map { OtherApp(pm.getApplicationLabel(it).toString(), it.packageName, inspector.installedAt(it.packageName)) }

        return ScanResult(findings, userApps.size, others)
    }

    fun isInstalled(context: Context, pkg: String): Boolean =
        runCatching { context.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)
}

private enum class Origin { SYSTEM, USER, FAKE_VENDOR }

private val SYSTEM_DIRS = listOf("/system/", "/product/", "/vendor/", "/system_ext/", "/odm/", "/oem/", "/preload/")

private const val SETUP_WINDOW_MS = 24 * 60 * 60 * 1000L   // 24 h desde el primer arranque

// Datos de las apps del sistema. Son lentos de calcular y no cambian mientras la app
// está abierta, así que se calculan una sola vez.
private class SystemData(private val pm: PackageManager) {

    // Apps de sistema "de verdad" (no se pueden falsificar sin root)
    val packages: Set<String> = pm.getInstalledApplications(0)
        .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }
        .map { it.packageName }
        .toSet()

    // Momento aproximado de la configuración inicial del móvil: la instalación más
    // antigua con fecha real entre las apps de sistema (algunos móviles ponen 2009
    // como fecha ficticia a las de sistema, esas se ignoran).
    val firstBoot: Long by lazy {
        packages.map { pm.installTime(it) }
            .filter { it > 1_262_304_000_000L }   // posterior a 2010
            .minOrNull() ?: 0L
    }

    // Huellas de los certificados con los que están firmadas las apps del sistema
    val signers: Set<String> by lazy { packages.flatMap { pm.signers(it) }.toSet() }

    companion object {
        private var instance: SystemData? = null

        @Synchronized
        fun get(pm: PackageManager): SystemData = instance ?: SystemData(pm).also { instance = it }
    }
}

private fun PackageManager.installTime(pkg: String): Long =
    runCatching { getPackageInfo(pkg, 0).firstInstallTime }.getOrDefault(0L)

// Huellas SHA-256 de los certificados que firman una app
@Suppress("DEPRECATION")
private fun PackageManager.signers(pkg: String): Set<String> = runCatching {
    val sigs: Array<Signature> = if (Build.VERSION.SDK_INT >= 28) {
        val info = getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
        when {
            info == null -> emptyArray()
            info.hasMultipleSigners() -> info.apkContentsSigners ?: emptyArray()
            else -> info.signingCertificateHistory ?: emptyArray()
        }
    } else {
        getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures ?: emptyArray()
    }
    sigs.map { sha256(it.toByteArray()) }.toSet()
}.getOrDefault(emptySet())

private fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

// Analiza apps. Se usa tanto en el escaneo como en el rastreo.
// Decide por NOMBRE contra las listas de Patterns.kt, destapa apps que se disfrazan
// con un paquete de fabricante y detecta clones de apps del sistema.
class Inspector(private val context: Context) {

    private val pm = context.packageManager

    private val system = SystemData.get(pm)

    private val originCache = HashMap<String, Origin>()

    // Todas las entradas del menú de apps: paquete -> nombres que muestra
    // (el nombre del icono puede no coincidir con el de la app)
    private val launcherLabels: Map<String, List<String>> by lazy {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        runCatching { pm.queryIntentActivities(launcher, 0) }.getOrDefault(emptyList())
            .groupBy({ it.activityInfo.packageName }, { it.loadLabel(pm).toString() })
    }

    // Nombres de las apps del sistema que tienen icono en el menú (Galería, Teléfono...):
    // nombre normalizado -> nombre tal cual se ve
    private val systemNames: Map<String, String> by lazy {
        val out = HashMap<String, String>()
        launcherLabels.filterKeys { it in system.packages }.forEach { (pkg, labels) ->
            val appLabel = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
            (labels + listOfNotNull(appLabel)).forEach { label ->
                val n = normalize(label)
                if (n.length >= 3) out.putIfAbsent(n, label.trim())
            }
        }
        out
    }

    fun isSystem(info: ApplicationInfo): Boolean = origin(info) == Origin.SYSTEM

    fun installedAt(pkg: String): Long = pm.installTime(pkg)

    fun inspect(info: ApplicationInfo): Finding? {
        val pkg = info.packageName
        val origin = origin(info)
        if (origin == Origin.SYSTEM || pkg == context.packageName || pkg in Patterns.SAFE_PACKAGES) return null

        val name = pm.getApplicationLabel(info).toString()
        val names = (listOf(name) + launcherLabels[pkg].orEmpty()).distinct()
        val (risk, reason) = when (origin) {
            Origin.FAKE_VENDOR -> Risk.ALTO to "Se hace pasar por app del fabricante"
            // Si coincide por varias vías, se queda la de más riesgo
            else -> listOfNotNull(cloneOf(pkg, names), classifyNames(names)).minByOrNull { it.first }
                ?: return null
        }

        // Si el icono se llama distinto, se enseña: es el nombre que ve el cliente
        val tags = names.drop(1).filter { fold(it) != fold(name) }.map { "Icono: ${shownName(it)}" }

        return Finding(shownName(name), pkg, risk, reason, installedAt(pkg), tags)
    }

    // ¿Se llama como una app del sistema sin estar firmada por nadie del sistema?
    // Una app legítima con el mismo nombre (p. ej. el Teléfono de Google instalado
    // desde Play en un Samsung) comparte firma con apps del sistema y no salta.
    // Las firmas solo se consultan si coincide el nombre: es lo más lento.
    private fun cloneOf(pkg: String, names: List<String>): Pair<Risk, String>? =
        cloneRisk(names, systemNames)?.takeUnless { signedBySystem(pkg) }

    // ¿Quién es realmente esta app?
    private fun origin(info: ApplicationInfo): Origin = originCache.getOrPut(info.packageName) {
        val pkg = info.packageName

        // 1. Marcas de sistema y particiones del sistema: no se pueden falsificar
        if ((info.flags and ApplicationInfo.FLAG_SYSTEM) != 0) return@getOrPut Origin.SYSTEM
        if ((info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) return@getOrPut Origin.SYSTEM
        if (SYSTEM_DIRS.any { (info.sourceDir ?: "").startsWith(it) }) return@getOrPut Origin.SYSTEM

        // 2. Sin prefijo de fabricante -> app normal del usuario
        if (Patterns.VENDOR_PREFIXES.none { pkg.startsWith(it) }) return@getOrPut Origin.USER

        // 3. Tiene prefijo de fabricante: hay que demostrarlo con algo infalsificable
        if (signedBySystem(pkg)) return@getOrPut Origin.SYSTEM
        val installed = installedAt(pkg)
        if (system.firstBoot > 0 && installed > 0 && installed - system.firstBoot < SETUP_WINDOW_MS) return@getOrPut Origin.SYSTEM

        // 4. Viene de una tienda, o de otro móvil al cambiar de teléfono, pero sin la firma
        //    del fabricante: ahí también hay adware, así que NO se da por buena; se analiza
        //    por nombre.
        val source = installer(pkg)
        if (source in Patterns.TRUSTED_STORES || source in Patterns.MIGRATION_TOOLS) return@getOrPut Origin.USER

        // 5. Ni firma ni tienda: se está disfrazando
        Origin.FAKE_VENDOR
    }

    // ¿La firma alguien que también firma apps del sistema de este móvil?
    private fun signedBySystem(pkg: String): Boolean = pm.signers(pkg).any { it in system.signers }

    @Suppress("DEPRECATION")
    private fun installer(pkg: String): String? = runCatching {
        if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pkg).installingPackageName
        else pm.getInstallerPackageName(pkg)
    }.getOrNull()
}
