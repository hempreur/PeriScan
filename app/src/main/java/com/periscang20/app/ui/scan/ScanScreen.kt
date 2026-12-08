package com.periscang20.app.ui.scan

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
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.TextButton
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
import com.periscang20.app.camera.CameraController
import com.periscang20.app.camera.ScanFrame
import com.periscang20.app.ui.common.ConfirmDialog
import com.periscang20.app.ui.common.Formats
import com.periscang20.app.ui.common.AppTopBar
import com.periscang20.app.ui.common.appContainer
import com.periscang20.app.ui.common.appViewModel
import com.periscang20.app.ui.theme.BrandColors
import kotlinx.coroutines.launch

@Composable
fun ScanScreen(onClose: () -> Unit) {
    val vm = appViewModel { c, h -> ScanViewModel(c, h) }
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val hardwareMode by vm.hardwareMode.collectAsStateWithLifecycle()
    val container = appContainer()
    // Codes lus par la gâchette du PDA (ou un lecteur en mode clavier).
    LaunchedEffect(Unit) { container.scanner.scans.collect { vm.onHardwareBarcode(it.code) } }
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
            AppTopBar(
                title = if (state.rapidMode) "Scan rapide" else "Scanner un produit",
                subtitle = inv?.let { "${it.name} · ${Formats.period(it.periodStart, it.periodEnd)}" },
                onBack = requestExit,
                actions = {
                    if (state.sessionCount > 0) {
                        Badge(containerColor = BrandColors.Green, contentColor = Color.White) {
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
                    if (hardwareMode && !state.useCamera) {
                        ScannerWaitPane(
                            title = "Appuyez sur la gâchette de scan",
                            message = "Visez le code-barres de l'étiquette de prix du produit.",
                            counterText = "${state.sessionCount} enregistré(s) · prochain scan n°${state.nextScanOrder}",
                            onCamera = { vm.setUseCamera(true) },
                            onManual = vm::manualEntry,
                            stopLabel = if (state.rapidMode) "ARRÊTER LE SCAN RAPIDE" else null,
                            onStop = onClose,
                        )
                    } else if (hasPermission) {
                        CameraPane(
                            canCapture = state.phase == ScanPhase.CAMERA,
                            autoDetect = settings.autoDetect,
                            liveCode = state.liveCode,
                            counterText = "${state.sessionCount} enregistré(s) · prochain scan n°${state.nextScanOrder}",
                            hint = "Placez l'étiquette de prix dans le cadre",
                            stopLabel = when {
                                state.mergeIntoDraft -> "ANNULER LA PHOTO"
                                hardwareMode -> "REVENIR AU SCANNER"
                                state.rapidMode -> "ARRÊTER LE SCAN RAPIDE"
                                else -> null
                            },
                            autoCaptureEvents = vm.autoCapture,
                            onToggleAutoDetect = { vm.setAutoDetect(!settings.autoDetect) },
                            onLiveBarcode = vm::onLiveBarcode,
                            onCaptured = vm::onCaptured,
                            onCaptureFailed = vm::onCaptureFailed,
                            onManual = vm::manualEntry,
                            onStop = {
                                when {
                                    state.mergeIntoDraft -> vm.cancelPhotoForDraft()
                                    hardwareMode -> vm.setUseCamera(false)
                                    else -> onClose()
                                }
                            },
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
fun CameraPane(
    canCapture: Boolean,
    autoDetect: Boolean?,
    liveCode: String?,
    counterText: String,
    hint: String,
    stopLabel: String?,
    autoCaptureEvents: kotlinx.coroutines.flow.Flow<Unit>,
    onToggleAutoDetect: () -> Unit,
    onLiveBarcode: (String?) -> Unit,
    onCaptured: (android.graphics.Bitmap) -> Unit,
    onCaptureFailed: (String) -> Unit,
    onManual: () -> Unit,
    onStop: () -> Unit,
) {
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

    val liveEnabled = autoDetect == true
    DisposableEffect(owner, liveEnabled) {
        ready = false
        controller.bind(
            owner = owner,
            previewView = previewView,
            liveAnalysis = liveEnabled,
            onLiveBarcode = onLiveBarcode,
            onReady = { ready = true; error = null; if (torch) controller.setTorch(true) },
            onError = { error = it },
        )
        onDispose { controller.unbind() }
    }
    DisposableEffect(Unit) { onDispose { controller.release() } }

    val capture: () -> Unit = {
        if (ready && canCapture) {
            controller.capture(viewW, viewH, frame, onResult = onCaptured, onError = onCaptureFailed)
        }
    }
    val currentCapture by rememberUpdatedState(capture)
    LaunchedEffect(Unit) {
        autoCaptureEvents.collect { currentCapture() }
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
                if (liveCode != null) BrandColors.Green else Color.White,
                Offset(left, top), Size(fw, fh), CornerRadius(24f, 24f), style = Stroke(width = 5f),
            )
        }

        Column(
            Modifier.align(Alignment.TopCenter).padding(12.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                hint,
                color = Color.White, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp),
            )
            if (liveEnabled) {
                Text(
                    when {
                        liveCode != null -> "Code-barres détecté : $liveCode — capture automatique…"
                        else -> "Détection automatique active — visez le code-barres de l'étiquette…"
                    },
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.background(BrandColors.Primary.copy(alpha = 0.85f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 5.dp),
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
                Button(onClick = onManual) { Text("Saisie manuelle") }
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).navigationBarsPadding().padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                counterText,
                color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
            )
            if (autoDetect != null) {
                FilterChip(
                    selected = autoDetect,
                    onClick = onToggleAutoDetect,
                    label = { Text("Détection auto", color = Color.White) },
                    leadingIcon = { Icon(Icons.Filled.AutoMode, null, tint = Color.White) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BrandColors.Green),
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
                    enabled = ready && canCapture,
                    modifier = Modifier.size(84.dp).border(4.dp, Color.White, CircleShape),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = BrandColors.Green),
                ) {
                    Icon(Icons.Filled.CameraAlt, "Capturer l'étiquette", modifier = Modifier.size(38.dp))
                }
                IconButton(onClick = onManual, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.Edit, "Saisie manuelle", tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
            if (stopLabel != null) {
                OutlinedButton(onClick = onStop) {
                    Icon(Icons.Filled.Stop, null, tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text(stopLabel, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun PermissionPane(permanentlyDenied: Boolean, onRequest: () -> Unit, onOpenSettings: () -> Unit, onManual: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.NoPhotography, null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.size(12.dp))
        Text("Accès à la caméra nécessaire", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(
            "PeriScanG20 utilise la caméra arrière uniquement pour lire les étiquettes. Les images restent sur le téléphone.",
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

/**
 * Écran d'attente du scanner intégré : l'utilisateur appuie sur la gâchette du PDA et vise
 * l'étiquette de prix. La caméra reste disponible pour photographier une étiquette.
 */
@Composable
fun ScannerWaitPane(
    title: String,
    message: String,
    counterText: String,
    onCamera: () -> Unit,
    onManual: () -> Unit,
    stopLabel: String?,
    onStop: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(132.dp).background(BrandColors.Primary.copy(alpha = 0.10f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.QrCodeScanner, null, tint = BrandColors.Primary, modifier = Modifier.size(72.dp))
        }
        Spacer(Modifier.size(20.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Spacer(Modifier.size(6.dp))
        Text(message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(14.dp))
        Text(counterText, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = BrandColors.GreenDark)
        Spacer(Modifier.size(24.dp))
        OutlinedButton(onClick = onCamera, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(Icons.Filled.CameraAlt, null); Spacer(Modifier.width(8.dp)); Text("Photographier une étiquette")
        }
        Spacer(Modifier.size(8.dp))
        OutlinedButton(onClick = onManual, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(Icons.Filled.Edit, null); Spacer(Modifier.width(8.dp)); Text("Saisie manuelle")
        }
        if (stopLabel != null) {
            Spacer(Modifier.size(8.dp))
            TextButton(onClick = onStop) { Text(stopLabel, fontWeight = FontWeight.Bold) }
        }
    }
}
