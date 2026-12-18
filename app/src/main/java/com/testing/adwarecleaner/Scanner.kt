package com.testing.adwarecleaner

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import java.security.MessageDigest
import java.text.Normalizer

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

// "Galería " -> "galeria", "Mis Archivos" -> "misarchivos"
private fun normalize(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase()
        .filter { it.isLetterOrDigit() }

// Nombre normalizado -> nombre del grupo de equivalencias (o null si no está en la tabla)
private val SYNONYM_GROUP: Map<String, String> =
    Patterns.SYSTEM_APP_SYNONYMS.flatMap { group -> group.map { it to group.first() } }.toMap()

// Analiza apps. Se usa tanto en el escaneo como en el rastreo.
// Decide por NOMBRE contra las listas de Patterns.kt, destapa apps que se disfrazan
// con un paquete de fabricante y detecta clones de apps del sistema.
class Inspector(private val context: Context) {

    private val pm = context.packageManager

    // Apps de sistema "de verdad" (no se pueden falsificar sin root)
    private val realSystemApps: List<String> = pm.getInstalledApplications(0)
        .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }
        .map { it.packageName }

    // Momento aproximado de la configuración inicial del móvil: la instalación más
    // antigua con fecha real entre las apps de sistema (algunos móviles ponen 2009
    // como fecha ficticia a las de sistema, esas se ignoran).
    private val firstBoot: Long = realSystemApps
        .mapNotNull { runCatching { pm.getPackageInfo(it, 0).firstInstallTime }.getOrNull() }
        .filter { it > 1_262_304_000_000L }   // posterior a 2010
        .minOrNull() ?: 0L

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
        val system = realSystemApps.toSet()
        launcherLabels.filterKeys { it in system }.forEach { (pkg, labels) ->
            val appLabel = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
            (labels + listOfNotNull(appLabel)).forEach { label ->
                val n = normalize(label)
                if (n.length >= 3) out.putIfAbsent(n, label.trim())
            }
        }
        out
    }

    // Grupo de equivalencias -> nombre de la app del sistema de ese grupo
    private val systemGroups: Map<String, String> by lazy {
        val out = HashMap<String, String>()
        systemNames.forEach { (n, label) -> SYNONYM_GROUP[n]?.let { out.putIfAbsent(it, label) } }
        out
    }

    // Huellas de los certificados con los que están firmadas las apps del sistema
    private val systemSigners: Set<String> by lazy {
        realSystemApps.flatMap { signers(it) }.toSet()
    }

    fun isSystem(info: ApplicationInfo): Boolean = origin(info) == Origin.SYSTEM

    fun installedAt(pkg: String): Long = installTime(pkg)

    fun inspect(info: ApplicationInfo): Finding? {
        val pkg = info.packageName
        val origin = origin(info)
        if (origin == Origin.SYSTEM || pkg == context.packageName || pkg in Patterns.SAFE_PACKAGES) return null

        val name = pm.getApplicationLabel(info).toString()
        val (risk, reason) = when (origin) {
            Origin.FAKE_VENDOR -> Risk.ALTO to "Se hace pasar por app del fabricante"
            // Si coincide por varias vías, se queda la de más riesgo
            else -> listOfNotNull(cloneOf(pkg, name), classify(name, pkg)).minByOrNull { it.first }
                ?: return null
        }

        return Finding(name, pkg, risk, reason, installTime(pkg))
    }

    // ¿Se llama igual que una app del sistema sin estar firmada por nadie del sistema?
    //  - Mismo nombre exacto (Galería = Galería): riesgo alto.
    //  - Nombre equivalente en otro idioma (Gallery ~ Galería): revisar.
    // Una app legítima con el mismo nombre (p. ej. el Teléfono de Google instalado
    // desde Play en un Samsung) comparte firma con apps del sistema y no salta.
    private fun cloneOf(pkg: String, name: String): Pair<Risk, String>? {
        val names = (listOf(name) + (launcherLabels[pkg] ?: emptyList()))
            .map { normalize(it) }
            .filter { it.length >= 3 }
            .distinct()
        if (names.isEmpty()) return null

        val exact = names.firstNotNullOfOrNull { systemNames[it] }
        val similar = if (exact == null) names.firstNotNullOfOrNull { n -> SYNONYM_GROUP[n]?.let { systemGroups[it] } } else null
        if (exact == null && similar == null) return null

        // Solo se consultan las firmas si hay coincidencia de nombre (es lo más lento)
        if (signers(pkg).any { it in systemSigners }) return null

        return if (exact != null) Risk.ALTO to "Imita a una app del sistema: \"$exact\""
        else Risk.MEDIO to "Nombre parecido a una app del sistema: \"$similar\""
    }

    // ¿Quién es realmente esta app?
    private fun origin(info: ApplicationInfo): Origin = originCache.getOrPut(info.packageName) {
        val pkg = info.packageName

        // 1. Marcas de sistema y particiones del sistema: no se pueden falsificar
        if ((info.flags and ApplicationInfo.FLAG_SYSTEM) != 0) return@getOrPut Origin.SYSTEM
        if ((info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) return@getOrPut Origin.SYSTEM
        if (SYSTEM_DIRS.any { (info.sourceDir ?: "").startsWith(it) }) return@getOrPut Origin.SYSTEM

        // 2. Sin prefijo de fabricante -> app normal del usuario
        val prefix = Patterns.VENDOR_PREFIXES.firstOrNull { pkg.startsWith(it) }
            ?: return@getOrPut Origin.USER

        // 3. Tiene prefijo de fabricante: hay que demostrarlo con algo infalsificable
        if (sameSignatureAsVendor(pkg, prefix)) return@getOrPut Origin.SYSTEM
        val installed = installTime(pkg)
        if (firstBoot > 0 && installed > 0 && installed - firstBoot < SETUP_WINDOW_MS) return@getOrPut Origin.SYSTEM

        // 4. Viene de una tienda pero sin la firma del fabricante: el adware también
        //    está en las tiendas, así que NO se da por buena; se analiza por nombre.
        if (installer(pkg) in Patterns.TRUSTED_STORES) return@getOrPut Origin.USER

        // 5. Ni firma ni tienda: se está disfrazando
        Origin.FAKE_VENDOR
    }

    // ¿Está firmada con la misma clave que alguna app de sistema de ese fabricante
    // (o con la clave de la propia plataforma)?
    private fun sameSignatureAsVendor(pkg: String, prefix: String): Boolean {
        val match = PackageManager.SIGNATURE_MATCH
        if (runCatching { pm.checkSignatures(pkg, "android") }.getOrNull() == match) return true
        return realSystemApps
            .filter { it.startsWith(prefix) && it != pkg }
            .take(10)
            .any { other -> runCatching { pm.checkSignatures(pkg, other) }.getOrNull() == match }
    }

    // Huellas SHA-256 de los certificados que firman una app
    @Suppress("DEPRECATION")
    private fun signers(pkg: String): Set<String> = runCatching {
        val sigs: Array<Signature> = if (Build.VERSION.SDK_INT >= 28) {
            val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
            when {
                info == null -> emptyArray()
                info.hasMultipleSigners() -> info.apkContentsSigners ?: emptyArray()
                else -> info.signingCertificateHistory ?: emptyArray()
            }
        } else {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures ?: emptyArray()
        }
        sigs.map { sha256(it.toByteArray()) }.toSet()
    }.getOrDefault(emptySet())

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    // Devuelve (riesgo, motivo) según el nombre, o null si no coincide nada.
    private fun classify(name: String, pkg: String): Pair<Risk, String>? {
        val n = name.trim()

        Patterns.NAME_PREFIXES.firstOrNull { n.startsWith(it) }
            ?.let { return Risk.ALTO to "El nombre empieza por \"$it\"" }

        Patterns.HIGH.firstOrNull { hit(n, pkg, it) }
            ?.let { return Risk.ALTO to "Coincide con \"$it\"" }

        Patterns.MEDIUM.firstOrNull { hit(n, pkg, it) }
            ?.let { return Risk.MEDIO to "Categoría habitual de adware: \"$it\"" }

        return null
    }

    // Solo el nombre visible: el paquete da falsos positivos
    @Suppress("UNUSED_PARAMETER")
    private fun hit(name: String, pkg: String, pattern: String): Boolean =
        name.contains(pattern, ignoreCase = true)

    private fun installTime(pkg: String): Long =
        runCatching { pm.getPackageInfo(pkg, 0).firstInstallTime }.getOrDefault(0L)

    @Suppress("DEPRECATION")
    private fun installer(pkg: String): String? = runCatching {
        if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pkg).installingPackageName
        else pm.getInstallerPackageName(pkg)
    }.getOrNull()
}
