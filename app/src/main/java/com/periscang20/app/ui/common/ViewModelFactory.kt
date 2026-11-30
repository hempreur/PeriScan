package com.periscang20.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.periscang20.app.AppContainer
import com.periscang20.app.PeriScanApplication

/**
 * Crée un ViewModel avec accès au conteneur de l'application et au SavedStateHandle
 * (qui contient les arguments de navigation et survit à la mort du processus).
 */
@Composable
inline fun <reified VM : ViewModel> appViewModel(
    key: String? = null,
    crossinline create: (AppContainer, SavedStateHandle) -> VM,
): VM {
    val app = LocalContext.current.applicationContext as PeriScanApplication
    return viewModel(
        key = key,
        factory = viewModelFactory {
            initializer { create(app.container, createSavedStateHandle()) }
        },
    )
}

@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as PeriScanApplication).container
