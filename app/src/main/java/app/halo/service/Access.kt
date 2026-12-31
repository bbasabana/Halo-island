package app.halo.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import app.halo.core.Guide
import app.halo.core.Step
import app.halo.home.HomeActivity

/** État des autorisations, et chemin le plus court vers chacune d'elles selon le téléphone. */
object Access {
    val maker: String get() = Build.MANUFACTURER.orEmpty()

    fun island(c: Context) = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':').any { ComponentName.unflattenFromString(it) == ComponentName(c, IslandService::class.java) }
    fun notifs(c: Context) = c.getSystemService(android.app.NotificationManager::class.java).isNotificationListenerAccessGranted(ComponentName(c, NotifService::class.java))
    val extras get() = buildList { add(Manifest.permission.ANSWER_PHONE_CALLS); if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT) }
    fun calls(c: Context) = extras.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    private fun alive(c: Context) = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

    fun done(c: Context) = buildSet { if (HomeActivity.held(c)) add(Step.HOME); if (notifs(c)) add(Step.NOTIFICATIONS); if (island(c)) add(Step.ISLAND); if (calls(c)) add(Step.CALLS); if (alive(c)) add(Step.ALIVE) }

    /** D'où vient l'installation : boutique, fichier, navigateur… 0 si Android ne le dit pas. */
    fun source(c: Context) = if (Build.VERSION.SDK_INT < 33) 0 else runCatching { c.packageManager.getInstallSourceInfo(c.packageName).packageSource }.getOrDefault(0)

    private fun Activity.first(vararg l: Intent) = l.any { runCatching { startActivity(it) }.isSuccess }

    /**
     * Accessibilité. One UI range les apps dans une page à part : on tente de l'ouvrir directement.
     * Ailleurs, la ligne de Halo est mise en évidence quand le téléphone sait le faire. [plain] : la page générale, si le raccourci n'a pas aidé.
     */
    fun openIsland(a: Activity, plain: Boolean = false): Boolean {
        val id = ComponentName(a, IslandService::class.java).flattenToString()
        val page = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).putExtra(":settings:fragment_args_key", id).putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", id) })
        return if (Guide.samsung(maker) && !plain) a.first(Intent("com.samsung.accessibility.installed_service"), page) else a.first(page, Intent(Settings.ACTION_SETTINGS))
    }

    /** Accès aux notifications : directement la page de Halo depuis Android 11. */
    fun openNotifs(a: Activity): Boolean {
        val list = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS); if (Build.VERSION.SDK_INT < 30) return a.first(list)
        return a.first(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(a, NotifService::class.java).flattenToString()), list)
    }

    fun openInfo(a: Activity) = a.first(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}")))

    /** Une seule fenêtre « Autoriser », proposée uniquement aux marques qui ferment les apps en arrière-plan. */
    @SuppressLint("BatteryLife") fun openAlive(a: Activity) = a.first(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${a.packageName}")), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
}
