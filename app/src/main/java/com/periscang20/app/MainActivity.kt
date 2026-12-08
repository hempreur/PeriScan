package com.periscang20.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.periscang20.app.data.settings.AppSettings
import android.view.KeyEvent
import com.periscang20.app.kiosk.KioskManager
import com.periscang20.app.scanner.KeyboardWedgeCapture
import com.periscang20.app.scanner.ScanInput
import com.periscang20.app.scanner.ScannerMode
import com.periscang20.app.ui.navigation.PeriScanNavHost
import com.periscang20.app.ui.theme.PeriScanTheme
import kotlinx.coroutines.flow.MutableSharedFlow

class MainActivity : ComponentActivity() {
    /** Appuis sur le bouton Accueil quand PeriScan est l'écran d'accueil : retour au tableau de bord. */
    private val homePresses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var hideBars = false
    private var currentSettings = AppSettings()
    private val container get() = (application as PeriScanApplication).container
    private val wedge = KeyboardWedgeCapture { code -> container.scanner.publish(ScanInput(code, ScanInput.Source.KEYBOARD)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PeriScanApplication).container
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val immersive = settings.kioskMode && settings.hideSystemBars
            LaunchedEffect(settings.scannerMode) {
                currentSettings = settings
                applyScannerClaim()
            }
            currentSettings = settings
            LaunchedEffect(immersive) {
                hideBars = immersive
                KioskManager.applySystemBars(window, immersive)
            }
            PeriScanTheme(themeMode = settings.themeMode, largeText = settings.largeText) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    PeriScanNavHost(homePresses = homePresses, kioskMode = settings.kioskMode)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homePresses.tryEmit(Unit)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Le mode immersif est réappliqué après une boîte de dialogue ou un retour au premier plan.
        if (hasFocus && hideBars) KioskManager.applySystemBars(window, true)
    }

    /** Le scanner intégré est réclamé au premier plan, sauf si l'utilisateur a choisi la caméra. */
    private fun applyScannerClaim() {
        val scanner = container.scanner
        if (currentSettings.scannerMode != ScannerMode.CAMERA && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            scanner.claim()
        } else {
            scanner.release()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (currentSettings.keyboardWedge && wedge.handle(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onPause() {
        // Rend le scanner aux autres applications (partage du PDF, réglages Android…).
        container.scanner.release()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        applyScannerClaim()
        // Les états de DLC sont recalculés avec la date réelle à chaque ouverture.
        (application as PeriScanApplication).container.refreshToday()
    }
}
