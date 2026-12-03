package dev.crossbeat.wear.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import dev.crossbeat.wear.extras.AppFilterScreen
import dev.crossbeat.wear.extras.CameraRemoteScreen
import dev.crossbeat.wear.extras.ContactsScreen
import dev.crossbeat.wear.demo.DemoHooks
import dev.crossbeat.wear.extras.FindPhoneScreen
import dev.crossbeat.wear.health.ui.HealthScreen
import dev.crossbeat.wear.link.LinkModule
import dev.crossbeat.wear.link.LinkService
import dev.crossbeat.wear.media.MediaScreen
import dev.crossbeat.wear.ui.theme.CrossbeatTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Entry point of the watch app: link status, pairing and the main menu. */
class MainActivity : ComponentActivity() {
    /** Route asked by the launching intent (the media tile), consumed by the nav host. */
    private val requestedRoute = MutableStateFlow<String?>(null)

    /** True while a demo screen (debug builds only) replaces the app content. */
    private var demoShown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Debug builds only: sample screens for the store screenshots, without the link.
        if (showDemo(intent)) return
        LinkModule.controller.start()
        lifecycleScope.launch {
            val paired = LinkModule.store.current()
            if (paired != null && !paired.bondLost) LinkService.start(this@MainActivity)
        }
        requestedRoute.value = intent.getStringExtra(EXTRA_ROUTE)
        setContent {
            CrossbeatTheme {
                AppScaffold {
                    CrossbeatNavHost(requestedRoute)
                }
            }
        }
    }

    /** Shows the demo screen asked by [intent], if any. Always false in release builds. */
    private fun showDemo(intent: Intent): Boolean {
        val demo = DemoHooks.content(this, intent) ?: return false
        demoShown = true
        setContent {
            CrossbeatTheme {
                AppScaffold { demo() }
            }
        }
        return true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (showDemo(intent)) return
        if (demoShown) {
            // Back from a demo to the real app: start over with the link.
            demoShown = false
            recreate()
            return
        }
        intent.getStringExtra(EXTRA_ROUTE)?.let { requestedRoute.value = it }
    }

    companion object {
        /** Optional route to open (the media tile opens [ROUTE_MEDIA]). */
        const val EXTRA_ROUTE = "route"
        const val ROUTE_MEDIA = Routes.MEDIA
    }
}

object Routes {
    const val HOME = "home"
    const val PAIR = "pair"
    const val MEDIA = "media"
    const val HEALTH = "health"
    const val FIND = "find"
    const val APPS = "apps"
    const val CAMERA = "camera"
    const val CONTACTS = "contacts"
    const val FORGET = "forget"
    const val DIAGNOSTICS = "diagnostics"
}

@Composable
private fun CrossbeatNavHost(requestedRoute: MutableStateFlow<String?>) {
    val nav = rememberSwipeDismissableNavController()
    val route by requestedRoute.collectAsState()
    SwipeDismissableNavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) { HomeScreen(onNavigate = { nav.navigate(it) }) }
        composable(Routes.PAIR) { PairingScreen(onPairing = { nav.popBackStack(Routes.HOME, inclusive = false) }) }
        composable(Routes.MEDIA) { MediaScreen() }
        composable(Routes.HEALTH) { HealthScreen() }
        composable(Routes.FIND) { FindPhoneScreen() }
        composable(Routes.APPS) { AppFilterScreen() }
        composable(Routes.CAMERA) { CameraRemoteScreen() }
        composable(Routes.CONTACTS) { ContactsScreen() }
        composable(Routes.DIAGNOSTICS) { DiagnosticsScreen() }
        composable(Routes.FORGET) { ForgetScreen(onDone = { nav.popBackStack(Routes.HOME, inclusive = false) }) }
    }
    LaunchedEffect(route) {
        val target = route ?: return@LaunchedEffect
        requestedRoute.value = null
        if (target != Routes.HOME && nav.currentDestination?.route != target) {
            nav.navigate(target) { launchSingleTop = true }
        }
    }
}
