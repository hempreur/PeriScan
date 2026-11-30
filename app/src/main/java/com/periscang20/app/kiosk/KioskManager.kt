package com.periscang20.app.kiosk

import android.app.Activity
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.Window
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.security.MessageDigest

/**
 * Mode launcher (kiosque).
 *
 * PeriScan déclare un alias d'activité « écran d'accueil » (catégorie HOME), désactivé par
 * défaut. Quand le mode launcher est activé :
 *  - l'alias est activé et Android demande à l'utilisateur de choisir PeriScan comme écran
 *    d'accueil par défaut (rôle HOME) ;
 *  - PeriScan démarre alors automatiquement avec le téléphone et le bouton Accueil y ramène ;
 *  - les barres système (notifications, navigation) sont masquées en mode immersif.
 * Pour revenir au launcher Android, l'alias est désactivé : Android repasse sur le launcher
 * d'origine.
 *
 * Limite Android : sans statut « propriétaire de l'appareil », une application ne peut pas
 * bloquer totalement le volet de notifications ; un glissement depuis le bord affiche les
 * barres quelques secondes.
 */
class KioskManager(private val context: Context) {
    private val pm: PackageManager get() = context.packageManager
    private val homeAlias = ComponentName(context, "com.periscang20.app.HomeAlias")

    /** L'écran d'accueil PeriScan est-il déclaré (alias activé) ? */
    fun isHomeEnabled(): Boolean =
        pm.getComponentEnabledSetting(homeAlias) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    fun setHomeEnabled(enabled: Boolean) {
        pm.setComponentEnabledSetting(
            homeAlias,
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    /** PeriScan est-il l'écran d'accueil par défaut du téléphone ? */
    fun isDefaultHome(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) return rm.isRoleHeld(RoleManager.ROLE_HOME)
        }
        val info = pm.resolveActivity(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY)
        return info?.activityInfo?.packageName == context.packageName
    }

    /**
     * Intention à lancer pour que l'utilisateur choisisse PeriScan comme écran d'accueil :
     * demande de rôle (Android 10+) ou, à défaut, réglages « Appli d'accueil ».
     */
    fun requestDefaultHomeIntent(): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                return rm.createRequestRoleIntent(RoleManager.ROLE_HOME)
            }
        }
        return homeSettingsIntent()
    }

    fun homeSettingsIntent(): Intent = Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Quitte le mode launcher et ouvre le launcher Android. */
    fun leaveToAndroidLauncher(activity: Activity?) {
        setHomeEnabled(false)
        val target = activity ?: context
        runCatching {
            target.startActivity(homeIntent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    companion object {
        fun homeIntent(): Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

        /** Masque (mode immersif) ou réaffiche les barres système. */
        fun applySystemBars(window: Window, hide: Boolean) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            if (hide) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }

        /** Empreinte du code de sortie (le code n'est jamais stocké en clair). */
        fun hashPin(pin: String): String =
            MessageDigest.getInstance("SHA-256").digest("periscan-kiosk:$pin".toByteArray())
                .joinToString("") { "%02x".format(it) }

        fun isValidPin(pin: String): Boolean = pin.length in 4..8 && pin.all { it.isDigit() }
    }
}
