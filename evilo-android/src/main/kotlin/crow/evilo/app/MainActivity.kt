package crow.evilo.app

import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import crow.evilo.ui.EviloBackKeyState
import crow.evilo.ui.EviloPlatformBackDelegate
import crow.evilo.ui.LocalEviloPlatformBackDelegate
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

class MainActivity : ComponentActivity() {
    private val appReady = mutableStateOf(false)
    private val foregroundGeneration = mutableStateOf(0)
    private val foreground = mutableStateOf(false)
    private var rootBackAction: () -> Unit = {}
    private val backKey = EviloBackKeyState()
    private val rootBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { rootBackAction() }
    }
    private val platformBack = object : EviloPlatformBackDelegate {
        override val handlesRootBack = true
        override val foregroundGeneration: Int get() = this@MainActivity.foregroundGeneration.value
        override val foreground: Boolean get() = this@MainActivity.foreground.value
        override fun rootBack(intercept: Boolean, onBack: () -> Unit) {
            rootBackAction = onBack
            rootBackCallback.isEnabled = intercept
        }
        override fun clearRootBack() {
            rootBackCallback.isEnabled = false
            rootBackAction = {}
        }
        override fun exit(): Boolean {
            // Explicit root Escape has no OS gesture. Native system Back bypasses
            // this callback once armed and retains the OS back-to-home animation.
            finish()
            return true
        }
    }
    private var localNetworkPermissionHandled = false
    private var localNetworkPermissionPending = false
    private val localNetworkPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        localNetworkPermissionPending = false
        localNetworkPermissionHandled = true
        appReady.value = true
        if (!granted) Toast.makeText(this, R.string.local_network_permission_denied, Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Native cold-launch splash ends at the first drawable Compose frame, not after a delay.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        val darkTheme = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        enableEdgeToEdge(
            statusBarStyle = if (darkTheme) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = if (darkTheme) SystemBarStyle.dark(Color.TRANSPARENT)
                // API 24-25 cannot draw dark navigation icons; API 26+ stays transparent.
                else SystemBarStyle.light(Color.TRANSPARENT, Color.rgb(0x1b, 0x1b, 0x1b)),
        )
        if (Build.VERSION.SDK_INT >= 29) {
            // Compose paints the reserved system-bar insets. Do not add a platform
            // contrast scrim over that surface, including three-button navigation.
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        // Keep manifest adjustResize: common home owns the only activity IME padding.
        // The root gate is registered before Compose's nested handlers, so sheets
        // and reader/detail routes retain precedence. The IME handles its own Back;
        // application callbacks stay registered during keyboard dismissal.
        onBackPressedDispatcher.addCallback(this, rootBackCallback)
        localNetworkPermissionHandled = savedInstanceState?.getBoolean(PERMISSION_HANDLED) ?: false
        localNetworkPermissionPending = savedInstanceState?.getBoolean(PERMISSION_PENDING) ?: false
        // Resolve permission before App initializes and refreshes installed LAN sources.
        val needsPermission = Build.VERSION.SDK_INT >= 37 && applicationInfo.targetSdkVersion >= 37 &&
            checkSelfPermission(LOCAL_NETWORK_PERMISSION) != PackageManager.PERMISSION_GRANTED
        appReady.value = !needsPermission || localNetworkPermissionHandled

        setContent {
            CompositionLocalProvider(LocalEviloPlatformBackDelegate provides platformBack) {
                if (appReady.value) crow.evilo.feature.reader.AndroidTranslationHost { App() } else AppStartup()
            }
        }
        if (!appReady.value && !localNetworkPermissionPending) {
            localNetworkPermissionPending = true
            localNetworkPermission.launch(LOCAL_NETWORK_PERMISSION)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        // Forward handled rotation/size changes to Compose's configuration and viewport observers.
        // Never call setContent/onCreate here: their disposal closes App's environment and sessions.
        super.onConfigurationChanged(newConfig)
    }

    override fun onResume() {
        super.onResume()
        foregroundGeneration.value += 1
        foreground.value = true
    }

    override fun onPause() {
        backKey.cancel()
        foreground.value = false
        rootBackCallback.isEnabled = false
        super.onPause()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        // The IME receives pre-IME events first. Once Back reaches the Activity,
        // route it through the existing handlers before Compose can consume it as focus exit.
        when (event.action) {
            KeyEvent.ACTION_DOWN -> backKey.onDown(event.repeatCount)
            KeyEvent.ACTION_UP -> if (backKey.onUp(event.isCanceled)) onBackPressedDispatcher.onBackPressed()
            else -> return super.dispatchKeyEvent(event)
        }
        return true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(PERMISSION_HANDLED, localNetworkPermissionHandled)
        outState.putBoolean(PERMISSION_PENDING, localNetworkPermissionPending)
        super.onSaveInstanceState(outState)
    }

    private companion object {
        const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
        const val PERMISSION_HANDLED = "localNetworkPermissionHandled"
        const val PERMISSION_PENDING = "localNetworkPermissionPending"
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App()
}
