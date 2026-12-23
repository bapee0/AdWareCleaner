<p align="center">
  <img src="docs/logo.png" width="200" alt="AdWare Cleaner">
</p>

<h1 align="center">AdWare Cleaner</h1>

<p align="center">
  Herramienta Android para detectar y eliminar adware en móviles de forma rápida y controlada.<br>
  Pensada para técnicos que limpian dispositivos de clientes.
</p>

<p align="center">
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Sin root" src="https://img.shields.io/badge/root-no%20necesario-E53935">
</p>

---

## ¿Por qué existe?

El adware típico de Android se instala desde Play Store disfrazado de limpiador, acelerador o lector de PDF. Una vez dentro, llena la pantalla de anuncios a pantalla completa, y cada anuncio lleva a instalar otra app parecida: una cadena que no para.

Limpiar un móvil así a mano significa entrar en **Ajustes > Aplicaciones** y revisar una a una buscando nombres como *Clean*, *Clear*, *Booster* o *PDF*. AdWare Cleaner automatiza exactamente ese proceso: filtra las sospechosas al instante y deja que el técnico las elimine con un toque.

## Funciones

| Pestaña | Qué hace |
|---|---|
| **Detectar** | Escanea las apps instaladas por el usuario y muestra las sospechosas, clasificadas por riesgo y **agrupadas por día de instalación**, porque el adware suele llegar en cadena. En cada día muestra también las otras apps instaladas esa misma jornada, por si alguna de la cadena se ha escapado del filtro. Permite eliminarlas una a una o todas las de riesgo alto seguidas, y **conservar** las que sean legítimas. Cuando no queda nada por revisar, ofrece generar el informe directamente. |
| **Rastrear** | Modo *"¿quién ha sido?"*: línea de tiempo de las apps que han abierto pantallas en los últimos 15 min, 1 h o 24 h. Si acaba de salir un anuncio, la app que lo lanzó suele aparecer arriba del todo, aunque tenga un nombre inocente. También lista las apps que pueden dibujar encima de otras, porque los anuncios mostrados así no salen en la línea de tiempo. |
| **Historial** | Registro de todas las apps eliminadas con la herramienta, con fecha, hora y cómo se encontraron (Escaneo, Rastreo o Manual). |
| **Informe** | Genera un PDF con los datos del dispositivo, las apps eliminadas (indicando cómo se encontró cada una), las pendientes y las revisadas y conservadas, listo para entregar al cliente. |

## Cómo detecta

La detección replica el método manual de un técnico: **buscar palabras clave en el nombre visible** de las apps. Se mira tanto el nombre que sale en Ajustes como el del icono, porque algunas usan uno inocente en el primero y el gancho en el segundo.

- **Riesgo alto**: nombres que contienen *clean*, *clear*, *boost*, *junk*, *cooler*, *limpia*, *acelera*, que empiezan por *#* o que están en blanco.
- **Revisar**: *pdf*, *qr*, *scanner*, *escáner*, *linterna*, *reader*, *document*, *recovery*, *recupera*... categorías donde abunda el adware pero también hay apps legítimas.

Además destapa dos trucos habituales, comprobando **firmas digitales** en lugar de nombres:

- **Clones de apps del sistema**: la típica segunda "Galería" o "Teléfono" idéntica a la original. Si una app de usuario se llama igual que una app del sistema y no está firmada por ningún desarrollador del sistema, se marca como clon. La original nunca aparece, y una app legítima del mismo nombre (por ejemplo, el Teléfono de Google instalado desde Play) tampoco, porque comparte firma con apps del sistema. También detecta nombres equivalentes en otro idioma, como una "Gallery" falsa en un móvil en español. Los nombres muy comunes (Calculadora, Notas...) salen en *Revisar*, porque también los usan apps legítimas.
- **Suplantación de fabricante**: apps que usan un nombre de paquete de fabricante (com.google, com.miui, com.samsung...) para pasar desapercibidas sin estar firmadas por él ni haber venido con el móvil.

Para evitar ruido:

- **Nunca se tocan las apps del sistema** ni las preinstaladas por el fabricante.
- Hay una **lista blanca** de apps legítimas (antivirus conocidos, Adobe, Microsoft...) que no se marcan aunque coincidan.
- La herramienta **nunca borra nada sola**: cada eliminación pasa por el diálogo nativo de Android y la confirma el técnico.

Todas las listas están en un único fichero, **Patterns.kt**, para ajustarlas sin tocar el resto del código.

## Instalación

1. Descarga el APK desde [Releases](../../releases).
2. Ábrelo en el móvil y permite la instalación desde origen desconocido.
3. Si Play Protect avisa, elige *Instalar de todos modos*.

Para el modo **Rastrear**, la primera vez hay que conceder el permiso de *acceso de uso*: la propia app lleva a la pantalla de ajustes correspondiente. En Android 15 o superior puede que antes haya que elegir *Permitir ajustes restringidos* en la ficha de la app; la app explica cómo.

Al terminar la limpieza, genera el informe y desinstala la herramienta (el historial se borra con ella).

### Permisos

| Permiso | Para qué |
|---|---|
| QUERY_ALL_PACKAGES | Ver todas las apps instaladas |
| REQUEST_DELETE_PACKAGES | Abrir el diálogo de desinstalación |
| PACKAGE_USAGE_STATS | Modo Rastrear (se concede a mano en ajustes) |

No pide permiso de internet: no se conecta a nada, no envía ningún dato fuera del dispositivo y no lleva claves ni credenciales dentro. Aunque alguien desmonte el APK, no hay nada que sacar. El historial también queda excluido de las copias de seguridad de Android.

## Compilar desde el código

Requisitos: Android Studio reciente y JDK incluido.

```bash
git clone https://github.com/bapee0/AdWareCleaner.git
```

Ábrelo en Android Studio, espera a que sincronice Gradle y pulsa **Run**. Para generar un APK instalable: **Build > Generate Signed App Bundle or APK > APK > release**.

GitHub Actions compila cada cambio, pasa los tests y prueba la app en un emulador con apps señuelo.

## Estructura

```
app/src/main/java/app/adwarecleaner/
├── Patterns.kt      # Listas de palabras, equivalencias de apps del sistema, fabricantes y lista blanca
├── Scanner.kt       # Lógica de detección (nombres, firmas, clones)
├── TextMatch.kt     # Comparación de nombres (tildes, caracteres invisibles, letras disfrazadas)
├── Tracker.kt       # Modo Rastrear (registro de uso de Android)
├── HistoryStore.kt  # Historial de eliminaciones
├── PdfReport.kt     # Generación del informe PDF
├── Screens.kt       # Interfaz (Jetpack Compose)
├── Theme.kt         # Colores y tema
├── MainViewModel.kt # Estado y lógica de la app
└── MainActivity.kt  # Conecta la interfaz con Android
```

## Aviso

Proyecto desarrollado con ayuda de IA como herramienta de trabajo personal. Úsala bajo tu responsabilidad y revisa siempre lo que vas a eliminar, sobre todo en la categoría *Revisar*.

---

<p align="center">Hecho por <a href="https://github.com/bapee0">bapee0</a> · BlumeSec</p>
