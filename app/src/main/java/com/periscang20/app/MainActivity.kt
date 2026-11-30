package com.periscang20.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.periscang20.app.data.settings.AppSettings
import com.periscang20.app.ui.navigation.PeriScanNavHost
import com.periscang20.app.ui.theme.PeriScanTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PeriScanApplication).container
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            PeriScanTheme(themeMode = settings.themeMode, largeText = settings.largeText) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    PeriScanNavHost()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Les états de DLC sont recalculés avec la date réelle à chaque ouverture.
        (application as PeriScanApplication).container.refreshToday()
    }
}
