package app.adwarecleaner

// =====================================================================
//  LISTAS DE DETECCIÓN — el único fichero que tendrás que tocar para
//  afinar qué se detecta. Todo se compara sin distinguir mayúsculas.
//
//  Solo se miran apps instaladas por el usuario; las del sistema y las
//  preinstaladas por el fabricante nunca se tocan.
// =====================================================================

object Patterns {

    // Se busca SOLO en el NOMBRE VISIBLE de la app (lo que ves en Ajustes > Aplicaciones),
    // sin distinguir mayúsculas ni tildes y en cualquier posición: "clean" pilla "Super Cleaner",
    // "CleanBoost" o "Phone Clean". Añade aquí las que te vayas encontrando.

    // RIESGO ALTO: casi siempre adware. Son las que borras sin pensarlo.
    val HIGH = listOf(
        "clean",        // cleaner, clean master, phone clean...
        "clear",        // clear cache, clear phone...
        "boost",        // booster, phone boost...
        "junk",
        "cooler",
        "limpia",       // limpiador, limpieza...
        "acelera",      // acelerador...
    )

    // REVISAR: muchas son adware, pero hay alguna legítima. Míralas antes de borrar.
    val MEDIUM = listOf(
        "pdf",
        "qr",
        "scanner",
        "escaner",      // con o sin tilde: las tildes se ignoran
        "flashlight",
        "linterna",
        "reader",       // all reader, doc reader, file reader...
        "document",     // también pilla "documento", "Lector de documentos"
        "recovery",     // file recovery, photo recovery...
        "recupera",     // recuperar, recuperación...
    )

    // CLONES DE APPS DEL SISTEMA: además de las palabras de arriba, la app detecta
    // apps de usuario que se llaman igual que una app del sistema (Galería, Teléfono...)
    // y que NO están firmadas por ningún desarrollador del sistema.
    // Esta tabla agrupa nombres equivalentes en varios idiomas, para pillar también
    // una "Gallery" falsa en un móvil en español. Escríbelos sin tildes ni espacios.
    // El primero de cada grupo es solo el nombre del grupo.
    val SYSTEM_APP_SYNONYMS = listOf(
        listOf("galeria", "gallery"),
        listOf("telefono", "phone", "llamadas", "dialer"),
        listOf("ajustes", "settings", "configuracion"),
        listOf("mensajes", "messages", "sms"),
        listOf("camara", "camera"),
        listOf("contactos", "contacts"),
        listOf("calculadora", "calculator"),
        listOf("reloj", "clock"),
        listOf("calendario", "calendar"),
        listOf("archivos", "files", "misarchivos", "myfiles", "gestordearchivos", "filemanager"),
        listOf("navegador", "browser", "internet"),
        listOf("correo", "email", "mail"),
        listOf("musica", "music"),
        listOf("notas", "notes"),
        listOf("tiempo", "weather", "clima", "eltiempo"),
        listOf("grabadora", "recorder", "voicerecorder", "grabadoradevoz"),
        listOf("radio", "fmradio", "radiofm"),
        listOf("brujula", "compass"),
    )

    // Grupos de la tabla anterior con nombres muy comunes: muchas apps legítimas se
    // llaman así, de modo que una coincidencia sale en "Revisar" y no en "Alto".
    val COMMON_SYSTEM_NAMES = setOf(
        "calculadora", "reloj", "calendario", "archivos", "navegador", "correo",
        "musica", "notas", "tiempo", "grabadora", "radio", "brujula",
    )

    // Prefijos: solo cuentan si el NOMBRE VISIBLE empieza por ellos (riesgo alto).
    val NAME_PREFIXES = listOf(
        "#",
    )

    // Fabricantes: apps preinstaladas de Xiaomi, Samsung, Google... que se pueden
    // desinstalar. Un paquete con estos prefijos solo se da por bueno si su firma
    // o su origen lo confirman; si no, se marca como suplantación (ver Scanner.kt).
    val VENDOR_PREFIXES = listOf(
        "com.android.", "android.", "com.google.",
        "com.miui.", "com.xiaomi.", "com.mi.", "com.mfashiongallery.",
        "com.samsung.", "com.sec.", "com.sem.",
        "com.huawei.", "com.hihonor.", "com.honor.",
        "com.oppo.", "com.coloros.", "com.heytap.", "com.oplus.", "com.realme.",
        "com.oneplus.", "com.vivo.", "com.iqoo.", "com.bbk.",
        "com.motorola.", "com.lenovo.", "com.zui.",
        "com.sony.", "com.sonymobile.", "com.lge.", "com.nokia.", "com.hmdglobal.",
        "com.asus.", "com.tcl.", "com.transsion.", "com.qualcomm.", "com.mediatek.",
        "com.facebook.appmanager", "com.facebook.services", "com.facebook.system",
    )

    // Tiendas oficiales. Una app con prefijo de fabricante instalada desde aquí pero SIN
    // su firma no se marca como suplantación, pero tampoco se da por buena: se analiza
    // por nombre como cualquier otra (en las tiendas también hay adware).
    // OJO: los instaladores de APK (packageinstaller) NO van aquí, eso es instalar a mano.
    val TRUSTED_STORES = setOf(
        "com.android.vending",                   // Google Play
        "com.xiaomi.market", "com.xiaomi.mipicks", "com.xiaomi.discover",
        "com.sec.android.app.samsungapps",       // Galaxy Store
        "com.huawei.appmarket",                  // AppGallery
        "com.heytap.market", "com.oppo.market",  // OPPO / Realme
        "com.bbk.appstore",                      // vivo
    )

    // Herramientas para pasar apps de un móvil a otro. Lo que instalan no se marca como
    // suplantación de fabricante, pero se analiza por nombre como cualquier otra.
    val MIGRATION_TOOLS = setOf(
        "com.sec.android.easyMover",             // Samsung Smart Switch
        "com.miui.huanji",                       // Xiaomi Mi Mover
        "com.hicloud.android.clone",             // Huawei Phone Clone
        "com.coloros.backuprestore",             // OPPO / Realme Clone Phone
        "com.oneplus.backuprestore",             // OnePlus Switch
        "com.vivo.easyshare",                    // vivo EasyShare
        "com.google.android.apps.restore",       // Copia de Google al estrenar móvil
    )

    // Apps legítimas que nunca se marcan aunque coincidan con algo de arriba.
    // Añade aquí cualquier falso positivo que te encuentres (nombre de paquete exacto).
    val SAFE_PACKAGES = setOf(
        "com.piriform.ccleaner",                 // CCleaner
        "com.avast.android.cleaner",             // Avast Cleanup
        "com.avast.android.mobilesecurity",      // Avast Antivirus
        "com.avg.cleaner",                       // AVG Cleaner
        "com.antivirus",                         // AVG Antivirus
        "com.bitdefender.security",              // Bitdefender
        "com.kaspersky.security.cloud",          // Kaspersky
        "com.kms.free",                          // Kaspersky (antigua)
        "com.eset.ems2.gp",                      // ESET
        "org.malwarebytes.antimalware",          // Malwarebytes
        "com.mcafee.android",                    // McAfee
        "com.adobe.reader",                      // Adobe Acrobat
        "com.adobe.scan.android",                // Adobe Scan
        "com.microsoft.office.officehubrow",     // Microsoft 365
        "com.microsoft.office.lens",             // Microsoft Lens
        "com.microsoft.launcher",                // Microsoft Launcher
        "com.microsoft.translator",              // Microsoft Translator
        "com.teslacoilsw.launcher",              // Nova Launcher
        "bitpit.launcher",                       // Niagara Launcher
        "com.duckduckgo.mobile.android",
        "com.cloudflare.onedotonedotonedotone",  // 1.1.1.1
        "com.nordvpn.android",
        "com.expressvpn.vpn",
        "ch.protonvpn.android",
    )
}

enum class Risk(val label: String) {
    ALTO("Alto"),
    MEDIO("Revisar"),
}
