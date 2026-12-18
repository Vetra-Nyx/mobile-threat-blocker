package com.example.safetyfirst

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.safetyfirst.ui.AboutScreen
import com.example.safetyfirst.ui.AppPrefs
import com.example.safetyfirst.ui.DashboardScreen
import com.example.safetyfirst.ui.Routes
import com.example.safetyfirst.ui.SettingScreen
import com.example.safetyfirst.ui.SettingsViewModel
import com.example.safetyfirst.ui.ThreatLogScreen
import com.example.safetyfirst.ui.ThreatsScreen
import com.example.safetyfirst.ui.VpnViewModel
import com.example.safetyfirst.ui.common.Navbar
import com.example.safetyfirst.vpn.SafetyFirstVpnService
import com.example.safetyfirst.vpn.VpnState

class MainActivity : ComponentActivity() {

    private val vpnViewModel: VpnViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()

    // Android shows its own "Allow VPN connection?" dialog the first time.
    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) {
            SafetyFirstVpnService.start(this)
        } else {
            Toast.makeText(this, "VPN permission is needed to filter threats", Toast.LENGTH_LONG).show()
        }
    }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)

        if (savedInstanceState == null && VpnState.status.value == VpnState.Status.OFF &&
            (AppPrefs.getAutoStart(this) || AppPrefs.getVpnWanted(this))
        ) {
            // Only start silently if permission was already granted; never pop a dialog on launch.
            if (VpnService.prepare(this) == null) SafetyFirstVpnService.start(this)
        }

        setContent {
            AppNavigation(
                vpnViewModel = vpnViewModel,
                settingsViewModel = settingsViewModel,
                onToggleProtection = ::toggleProtection,
            )
        }
    }

    private fun toggleProtection() {
        if (VpnState.status.value == VpnState.Status.ON || VpnState.status.value == VpnState.Status.STARTING) {
            SafetyFirstVpnService.stop(this)
            return
        }
        val prepare = VpnService.prepare(this)
        if (prepare != null) vpnPermission.launch(prepare) else SafetyFirstVpnService.start(this)
    }
}

@Composable
fun AppNavigation(
    vpnViewModel: VpnViewModel,
    settingsViewModel: SettingsViewModel,
    onToggleProtection: () -> Unit,
) {
    val navController = rememberNavController()

    fun go(route: String) = navController.navigate(route) {
        popUpTo(Routes.DashboardScreen)
        launchSingleTop = true
    }

    val navbar: @Composable () -> Unit = {
        Navbar(
            { go(Routes.DashboardScreen) },
            { go(Routes.ThreatsScreen) },
            { go(Routes.SettingScreen) },
        )
    }

    NavHost(navController = navController, startDestination = Routes.DashboardScreen) {
        composable(Routes.DashboardScreen) {
            DashboardScreen(vpnViewModel, onToggleProtection, navbar)
        }
        composable(Routes.ThreatsScreen) {
            ThreatsScreen(vpnViewModel, navbar) { navController.navigate(Routes.ThreatLogScreen) }
        }
        composable(Routes.ThreatLogScreen) {
            ThreatLogScreen(vpnViewModel, navbar)
        }
        composable(Routes.SettingScreen) {
            SettingScreen(settingsViewModel, vpnViewModel, navbar) { navController.navigate(Routes.AboutScreen) }
        }
        composable(Routes.AboutScreen) {
            AboutScreen(backClick = { navController.popBackStack() })
        }
    }
}
