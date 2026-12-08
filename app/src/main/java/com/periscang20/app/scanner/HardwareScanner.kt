package com.periscang20.app.scanner

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Code lu par un lecteur matériel (scanner intégré Honeywell ou lecteur en mode clavier). */
data class ScanInput(val code: String, val source: Source, val symbology: String? = null) {
    enum class Source { HONEYWELL, KEYBOARD }
}

/** Mode de lecture des codes-barres choisi dans les paramètres. */
enum class ScannerMode(val label: String) {
    AUTO("Automatique"),
    HARDWARE("Scanner intégré (gâchette)"),
    CAMERA("Caméra uniquement"),
}

/**
 * Scanner intégré des PDA Honeywell (ScanPal EDA51, CT40, CT60…) via l'« Intent API »
 * Honeywell, sans bibliothèque externe :
 *  - au premier plan, l'application « réclame » le scanner (ACTION_CLAIM_SCANNER) en
 *    demandant l'envoi des codes lus par intention (DPR_DATA_INTENT) ;
 *  - un appui sur la gâchette décode le code et le service Honeywell l'envoie à PeriScan ;
 *  - en arrière-plan, le scanner est rendu (ACTION_RELEASE_SCANNER) aux autres applications.
 * Tous les codes lus (Honeywell ou lecteur en mode clavier) passent par [scans].
 */
class HardwareScanner(private val context: Context) {
    private val _scans = MutableSharedFlow<ScanInput>(extraBufferCapacity = 8)
    val scans: SharedFlow<ScanInput> = _scans.asSharedFlow()

    private var claimed = false
    private var registered = false

    /** Le service de lecture Honeywell est-il présent sur l'appareil ? */
    val isHoneywellAvailable: Boolean by lazy {
        val pkgInstalled = try {
            context.packageManager.getPackageInfo(SERVICE_PACKAGE, 0); true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
        pkgInstalled || Build.MANUFACTURER.equals("Honeywell", ignoreCase = true)
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action != ACTION_BARCODE_DATA) return
            val data = intent.getStringExtra("data")?.trim().orEmpty()
            if (data.isNotEmpty()) publish(ScanInput(clean(data), ScanInput.Source.HONEYWELL, intent.getStringExtra("codeId")))
        }
    }

    /** Transmet un code lu (utilisé aussi par la capture des lecteurs en mode clavier). */
    fun publish(input: ScanInput): Boolean = _scans.tryEmit(input.copy(code = clean(input.code)))

    /** Réclame le scanner Honeywell (à appeler quand l'application passe au premier plan). */
    fun claim() {
        if (!isHoneywellAvailable) return
        if (!registered) {
            ContextCompat.registerReceiver(context, receiver, IntentFilter(ACTION_BARCODE_DATA), ContextCompat.RECEIVER_EXPORTED)
            registered = true
        }
        val properties = Bundle().apply {
            putBoolean("DPR_DATA_INTENT", true)
            putString("DPR_DATA_INTENT_ACTION", ACTION_BARCODE_DATA)
            // Pas de saisie clavier simulée pendant que PeriScan détient le scanner.
            putBoolean("DPR_WEDGE", false)
            putBoolean("TRIG_ENABLE", true)
        }
        runCatching {
            context.sendBroadcast(
                Intent(ACTION_CLAIM_SCANNER)
                    .setPackage(SERVICE_PACKAGE)
                    .putExtra(EXTRA_SCANNER, "dcs.scanner.imager")
                    .putExtra(EXTRA_PROFILE, "DEFAULT")
                    .putExtra(EXTRA_PROPERTIES, properties),
            )
            claimed = true
        }
    }

    /** Rend le scanner aux autres applications (application en arrière-plan). */
    fun release() {
        if (registered) {
            runCatching { context.unregisterReceiver(receiver) }
            registered = false
        }
        if (!claimed) return
        runCatching { context.sendBroadcast(Intent(ACTION_RELEASE_SCANNER).setPackage(SERVICE_PACKAGE)) }
        claimed = false
    }

    companion object {
        const val SERVICE_PACKAGE = "com.intermec.datacollectionservice"
        const val ACTION_CLAIM_SCANNER = "com.honeywell.aidc.action.ACTION_CLAIM_SCANNER"
        const val ACTION_RELEASE_SCANNER = "com.honeywell.aidc.action.ACTION_RELEASE_SCANNER"
        const val EXTRA_SCANNER = "com.honeywell.aidc.extra.EXTRA_SCANNER"
        const val EXTRA_PROFILE = "com.honeywell.aidc.extra.EXTRA_PROFILE"
        const val EXTRA_PROPERTIES = "com.honeywell.aidc.extra.EXTRA_PROPERTIES"
        const val ACTION_BARCODE_DATA = "com.periscang20.app.action.BARCODE_DATA"

        /** Retire les caractères de contrôle (préfixes/suffixes éventuels du lecteur). */
        fun clean(code: String): String = code.filter { it.code >= 32 }.trim()
    }
}
