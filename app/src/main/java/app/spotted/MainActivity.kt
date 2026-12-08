package app.spotted

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import app.spotted.ui.CameraScreen
import app.spotted.ui.CompanyScreen
import app.spotted.ui.HomeScreen
import app.spotted.ui.Ink
import app.spotted.ui.ResultScreen
import app.spotted.ui.SpottedTheme
import app.spotted.ui.Type
import app.spotted.ui.marker
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            SpottedTheme {
                val snackbar = remember { SnackbarHostState() }
                val busy by vm.busy.collectAsState()
                val scans by vm.store.scans.collectAsState()
                val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
                LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
                // Ask for the weekly digest permission once there is something to report.
                LaunchedEffect(scans.isNotEmpty()) {
                    if (scans.isNotEmpty() && Build.VERSION.SDK_INT >= 33) {
                        val prefs = getSharedPreferences("app", MODE_PRIVATE)
                        if (!prefs.getBoolean("asked_notify", false)) {
                            prefs.edit().putBoolean("asked_notify", true).apply()
                            notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }
                BackHandler(enabled = vm.screens.size > 1) { vm.back() }
                Surface(Modifier.fillMaxSize(), color = Ink.Paper) {
                    Box(Modifier.fillMaxSize()) {
                        when (val s = vm.screen) {
                            Screen.Home -> HomeScreen(vm, this@MainActivity)
                            is Screen.Camera -> CameraScreen(vm, s.product)
                            is Screen.Result -> ResultScreen(vm, s.id)
                            is Screen.CompanyPage -> CompanyScreen(vm, s.t, this@MainActivity)
                        }
                        // Paper behind the status bar, so content scrolls under it cleanly.
                        if (vm.screen !is Screen.Camera) Box(
                            Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Ink.Paper),
                        )
                        busy?.let { msg ->
                            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                                Column(
                                    Modifier.background(Ink.Paper, androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    CircularProgressIndicator(color = Ink.Ink, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
                                    Spacer(Modifier.height(14.dp))
                                    Text(msg, style = Type.BodyStrong, modifier = Modifier.marker())
                                    Text("On this phone. Nothing is uploaded.", style = Type.Small, color = Ink.Faded)
                                }
                            }
                        }
                        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 84.dp))
                        SeekerConnectDialogs(vm.dialogs)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** "Share" a receipt picture (an e-mailed receipt, a screenshot) to Spotted. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND || intent.type?.startsWith("image/") != true) return
        val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) ?: return
        vm.scanUri(uri)
    }

    override fun onResume() {
        super.onResume()
        vm.refresh()
    }
}
