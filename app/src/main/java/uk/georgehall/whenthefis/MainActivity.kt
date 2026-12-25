package uk.georgehall.whenthefis

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import dagger.hilt.android.AndroidEntryPoint
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.push.Notifier
import uk.georgehall.whenthefis.ui.AppRoot
import uk.georgehall.whenthefis.ui.AppViewModel
import uk.georgehall.whenthefis.ui.theme.AuroraTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    @javax.inject.Inject lateinit var live: uk.georgehall.whenthefis.sync.LiveSync
    @javax.inject.Inject lateinit var nowBar: uk.georgehall.whenthefis.push.NowBar

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { !vm.ready.value }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        handle(intent)
        // While any screen is visible: check GET /sync every minute (and on push, resume, network back).
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { live.foregroundLoop() }
        }
        setContent {
            // Light or dark system bar icons to match the chosen theme.
            val dark = uk.georgehall.whenthefis.ui.theme.Themes.current.dark
            androidx.compose.runtime.LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            AuroraTheme { AppRoot(vm) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.onForeground()
        live.poke()
        lifecycleScope.launch { runCatching { nowBar.refresh(force = true) } }
    }

    private fun handle(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "whenthef") vm.openLink(uri, intent.getStringExtra(Notifier.EXTRA_SERVER_NOTIF))
    }
}
