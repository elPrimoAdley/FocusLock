package com.example.focuslock

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.example.focuslock.ui.navigation.FocusAppScaffold
import com.example.focuslock.ui.theme.FocusLockTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            Log.i("MainActivity", "Permission POST_NOTIFICATIONS accordée.")
        } else {
            Log.w("MainActivity", "Permission POST_NOTIFICATIONS refusée.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // Activation Edge-to-Edge sombre (1.2)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            FocusLockTheme {
                FocusAppScaffold()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // 3.9 & 3.22 : Déclencheur automatique au retour de l'application au premier plan
        val container = (applicationContext as FocusLockApplication).container
        lifecycleScope.launch(Dispatchers.IO) {
            val now = container.clock.instant()
            container.focusSessionRepository.completeExpiredSessions(now)
            container.gamificationCoordinator.applyOverdue(now)
            container.usageSnapshotter.catchUpUntilYesterday(now)
            // 4.20 : Purge idempotente des logs d'audit de plus de 90 jours
            container.blockAuditRepository.deleteLogsOlderThan(now.minusSeconds(90L * 86_400L))
        }
    }
}