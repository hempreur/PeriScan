package com.fresh7.app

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
import com.fresh7.app.data.settings.AppSettings
import com.fresh7.app.ui.navigation.Fresh7NavHost
import com.fresh7.app.ui.theme.Fresh7Theme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as Fresh7Application).container
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            Fresh7Theme(themeMode = settings.themeMode, largeText = settings.largeText) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Fresh7NavHost()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Les états de DLC sont recalculés avec la date réelle à chaque ouverture.
        (application as Fresh7Application).container.refreshToday()
    }
}
