package com.fresh7.app.ui.scan

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.NoPhotography
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fresh7.app.camera.CameraController
import com.fresh7.app.camera.ScanFrame
import com.fresh7.app.ocr.LabelAnalyzer
import com.fresh7.app.ui.common.ConfirmDialog
import com.fresh7.app.ui.common.Formats
import com.fresh7.app.ui.common.Fresh7TopBar
import com.fresh7.app.ui.common.appContainer
import com.fresh7.app.ui.common.fresh7ViewModel
import com.fresh7.app.ui.theme.Fresh7Colors
import kotlinx.coroutines.launch

@Composable
fun ScanScreen(onClose: () -> Unit) {
    val vm = fresh7ViewModel { c, h -> ScanViewModel(c, h) }
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val today by appContainer().today.collectAsState()
    val context = LocalContext.current
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirmExit by remember { mutableStateOf(false) }

    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var permissionAsked by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted; permissionAsked = true
    }
    LaunchedEffect(Unit) { if (!hasPermission && !permissionAsked) permissionLauncher.launch(Manifest.permission.CAMERA) }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is ScanEvent.Saved -> scope.launch {
                    snack.currentSnackbarData?.dismiss()
                    snack.showSnackbar("✔ « ${e.product.name} » enregistré · DLC ${Formats.date(e.product.expiryDate)} · scan n°${e.product.scanOrder}")
                }
                ScanEvent.Close -> onClose()
                is ScanEvent.Message -> scope.launch { snack.showSnackbar(e.text) }
                ScanEvent.AutoCapture -> Unit // géré par la vue caméra
            }
        }
    }

    val inv = state.inventory
    LaunchedEffect(inv?.isCompleted) {
        // Un inventaire terminé ne peut pas recevoir de nouveaux produits.
        if (inv?.isCompleted == true) onClose()
    }

    val inValidation = state.phase == ScanPhase.VALIDATION
    val requestExit = { if (inValidation) confirmExit = true else onClose() }
    BackHandler(enabled = inValidation) { confirmExit = true }

    Scaffold(
        topBar = {
            Fresh7TopBar(
                title = if (state.rapidMode) "Scan rapide" else "Scanner un produit",
                subtitle = inv?.let { "${it.name} · ${Formats.period(it.periodStart, it.periodEnd)}" },
                onBack = requestExit,
                actions = {
                    if (state.sessionCount > 0) {
                        Badge(containerColor = Fresh7Colors.FreshGreen, contentColor = Color.White) {
                            Text("${state.sessionCount}", fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("Rapide", style = MaterialTheme.typography.labelMedium)
                    Switch(checked = state.rapidMode, onCheckedChange = vm::setRapidMode, modifier = Modifier.padding(horizontal = 6.dp))
                },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (state.phase) {
                ScanPhase.VALIDATION -> ValidationPanel(state, today, settings.reuseLastDlc, vm)
                else -> {
                    if (hasPermission) {
                        CameraPane(
                            vm = vm,
                            state = state,
                            autoDetect = settings.autoDetect,
                            onStop = onClose,
                        )
                    } else {
                        PermissionPane(
                            permanentlyDenied = permissionAsked,
                            onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            onOpenSettings = {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                                )
                            },
                            onManual = vm::manualEntry,
                        )
                    }
                    if (state.phase == ScanPhase.PROCESSING) {
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = Color.White)
                                Spacer(Modifier.size(12.dp))
                                Text("Lecture de l'étiquette…", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmExit) {
        ConfirmDialog(
            title = "Quitter sans enregistrer ?",
            message = "Le produit en cours de validation ne sera pas enregistré. Les produits déjà validés sont conservés.",
            confirmLabel = "Quitter",
            destructive = true,
            onConfirm = { confirmExit = false; vm.cancelDraft(); onClose() },
            onDismiss = { confirmExit = false },
        )
    }
}

@Composable
private fun CameraPane(vm: ScanViewModel, state: ScanUiState, autoDetect: Boolean, onStop: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val controller = remember { CameraController(context) }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val frame = remember { ScanFrame() }
    var torch by rememberSaveable { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var viewW by remember { mutableIntStateOf(0) }
    var viewH by remember { mutableIntStateOf(0) }
    val labelAnalyzer = remember { LabelAnalyzer() }

    DisposableEffect(owner, autoDetect) {
        ready = false
        controller.bind(
            owner = owner,
            previewView = previewView,
            liveAnalysis = autoDetect,
            labelAnalyzer = labelAnalyzer,
            onLive = { a, lines -> vm.onLiveAnalysis(a, lines) },
            onReady = { ready = true; error = null; if (torch) controller.setTorch(true) },
            onError = { error = it },
        )
        onDispose { controller.unbind() }
    }
    DisposableEffect(Unit) { onDispose { controller.release() } }

    val capture: () -> Unit = {
        if (ready && state.phase == ScanPhase.CAMERA) {
            controller.capture(viewW, viewH, frame, onResult = vm::onCaptured, onError = vm::onCaptureFailed)
        }
    }
    val currentCapture by rememberUpdatedState(capture)
    LaunchedEffect(Unit) {
        vm.events.collect { if (it is ScanEvent.AutoCapture) currentCapture() }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize().onSizeChanged { viewW = it.width; viewH = it.height },
        )
        // Zone de cadrage : assombrit l'extérieur, coins verts.
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val fw = size.width * frame.widthFraction
            val fh = size.height * frame.heightFraction
            val left = (size.width - fw) / 2
            val top = size.height * frame.centerYFraction - fh / 2
            drawRect(Color.Black.copy(alpha = 0.45f))
            drawRoundRect(Color.Transparent, Offset(left, top), Size(fw, fh), CornerRadius(24f, 24f), blendMode = BlendMode.Clear)
            drawRoundRect(
                if (state.liveDate != null) Fresh7Colors.FreshGreen else Color.White,
                Offset(left, top), Size(fw, fh), CornerRadius(24f, 24f), style = Stroke(width = 5f),
            )
        }

        Column(
            Modifier.align(Alignment.TopCenter).padding(12.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Placez l'étiquette dans le cadre",
                color = Color.White, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp),
            )
            if (autoDetect) {
                Text(
                    when {
                        state.liveDate != null -> "Date détectée : ${Formats.date(state.liveDate)} — capture automatique…"
                        state.liveLines > 0 -> "Texte détecté (${state.liveLines} ligne(s)) — recherche d'une DLC…"
                        else -> "Détection automatique active — recherche de texte…"
                    },
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.background(Fresh7Colors.DarkGreen.copy(alpha = 0.85f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }

        error?.let {
            Column(
                Modifier.align(Alignment.Center).padding(24.dp).background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(16.dp)).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Filled.NoPhotography, null, tint = Color.White, modifier = Modifier.size(48.dp))
                Text(it, color = Color.White, textAlign = TextAlign.Center)
                Spacer(Modifier.size(8.dp))
                Button(onClick = vm::manualEntry) { Text("Saisie manuelle") }
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).navigationBarsPadding().padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "${state.sessionCount} enregistré(s) · prochain scan n°${state.nextScanOrder}",
                color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = autoDetect,
                    onClick = { vm.setAutoDetect(!autoDetect) },
                    label = { Text("Détection auto", color = Color.White) },
                    leadingIcon = { Icon(Icons.Filled.AutoMode, null, tint = Color.White) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Fresh7Colors.FreshGreen),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { torch = !torch; controller.setTorch(torch) },
                    enabled = ready && controller.hasFlash,
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(if (torch) Icons.Filled.FlashOn else Icons.Filled.FlashOff, if (torch) "Éteindre le flash" else "Allumer le flash", tint = Color.White, modifier = Modifier.size(30.dp))
                }
                FilledIconButton(
                    onClick = capture,
                    enabled = ready && state.phase == ScanPhase.CAMERA,
                    modifier = Modifier.size(84.dp).border(4.dp, Color.White, CircleShape),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Fresh7Colors.FreshGreen),
                ) {
                    Icon(Icons.Filled.CameraAlt, "Capturer l'étiquette", modifier = Modifier.size(38.dp))
                }
                IconButton(onClick = vm::manualEntry, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.Edit, "Saisie manuelle", tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
            if (state.rapidMode) {
                OutlinedButton(onClick = onStop) {
                    Icon(Icons.Filled.Stop, null, tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text("ARRÊTER LE SCAN RAPIDE", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun PermissionPane(permanentlyDenied: Boolean, onRequest: () -> Unit, onOpenSettings: () -> Unit, onManual: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.NoPhotography, null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.size(12.dp))
        Text("Accès à la caméra nécessaire", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(
            "FRESH7 utilise la caméra arrière uniquement pour lire les étiquettes. Les images restent sur le téléphone.",
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(16.dp))
        Button(onClick = onRequest, modifier = Modifier.fillMaxWidth()) { Text("Autoriser la caméra") }
        if (permanentlyDenied) {
            OutlinedButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) { Text("Ouvrir les paramètres Android") }
        }
        OutlinedButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) { Text("Saisir le produit manuellement") }
    }
}
