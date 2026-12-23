package app.adwarecleaner

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels

// Solo conecta la interfaz con Android; la lógica está en MainViewModel.
class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    private val uninstaller = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        openUninstall(vm.onUninstallClosed())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        val actions = Actions(
            scan = vm::scan,
            uninstall = { f, source -> openUninstall(vm.requestOne(f, source)) },
            uninstallAllHigh = { openUninstall(vm.requestAllHigh()) },
            keep = vm::keep,
            undoKeep = vm::undoKeep,
            clearHistory = vm::clearHistory,
            writePdf = vm::writePdf,
            openUsageSettings = { Tracker.openSettings(this) },
            openAppInfo = { Tracker.openAppInfo(this) },
            refreshTrace = vm::refreshTrace,
            setTraceMinutes = vm::setTraceMinutes,
        )

        setContent {
            AdwareTheme {
                AppRoot(vm.state, actions)
            }
        }
    }

    // Al abrir la app y cada vez que volvemos de otra pantalla (desinstalar, ajustes...)
    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    // Abre el diálogo nativo de Android. El usuario confirma cada borrado.
    // Con EXTRA_RETURN_RESULT, Android avisa cuando ha terminado de desinstalar.
    private fun openUninstall(pkg: String?) {
        if (pkg == null) return
        runCatching {
            uninstaller.launch(
                Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).putExtra(Intent.EXTRA_RETURN_RESULT, true)
            )
        }.onFailure {
            Toast.makeText(this, "Este móvil no deja abrir el desinstalador", Toast.LENGTH_LONG).show()
        }
    }
}
