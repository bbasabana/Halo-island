package app.halo.service

import android.Manifest
import android.app.NotificationManager
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.*
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import app.halo.Halo
import app.halo.Prefs
import app.halo.R
import app.halo.core.*
import app.halo.island.IslandController
import app.halo.island.Torch
import app.halo.ui.LockActivity
import app.halo.ui.Tint
import java.text.DateFormat
import java.util.Date

/** Événements du téléphone. Tout arrive par rappel du système : aucune interrogation périodique. */
class SystemSource(private val c: Context, private val onPower: (screenOn: Boolean) -> Unit) {
    private val audio = c.getSystemService(AudioManager::class.java); private val nm = c.getSystemService(NotificationManager::class.java)
    private val cm = c.getSystemService(ConnectivityManager::class.java); private val pm = c.getSystemService(PowerManager::class.java)
    private var screenOn = pm.isInteractive
    private var ringer = audio.ringerMode; private var dnd = nm.currentInterruptionFilter
    private var lastLow = 101; private var wasLocked = false
    private var devicesSeen = false; private var offline = false; private var online = cm.activeNetwork != null
    private val thermal = PowerManager.OnThermalStatusChangedListener { s -> Halo.ui.post { Halo.thermal = s; onPower(screenOn) } }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, i: Intent) { runCatching { handle(i) } }
    }

    private fun handle(i: Intent) {
        when (i.action) {
            Intent.ACTION_SCREEN_OFF -> { screenOn = false; onPower(false); LockActivity.arm(c) }
            Intent.ACTION_DATE_CHANGED -> WidgetRefresh.all(c)
            Intent.ACTION_SCREEN_ON -> {
                screenOn = true; onPower(true); wasLocked = Halo.locked
                if (wasLocked) Halo.post(IslandEvent("lock", Kind.LOCK, tr("Verrouillé", "Locked")))
            }
            Intent.ACTION_USER_PRESENT -> { Halo.remove("lock"); Halo.post(IslandEvent("lock", Kind.UNLOCK, tr("Déverrouillé", "Unlocked"))) }
            Intent.ACTION_POWER_CONNECTED -> Halo.ui.postDelayed({ charging() }, 700) // laisse le système estimer la durée
            Intent.ACTION_POWER_DISCONNECTED -> { lastLow = 101; Halo.remove("power") }
            Intent.ACTION_BATTERY_CHANGED -> battery(i)
            PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> onPower(screenOn)
            AudioManager.RINGER_MODE_CHANGED_ACTION -> ringer()
            NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> focus()
            Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                val on = i.getBooleanExtra("state", false)
                net(if (on) tr("Mode avion", "Airplane mode") else tr("Mode avion coupé", "Airplane mode off"), R.drawable.ic_airplanemode_active, if (on) Tint.ORANGE else Tint.WHITE)
            }
            "android.media.VOLUME_CHANGED_ACTION" -> {
                val s = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1); if (s < 0) return
                val v = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", 0); if (v == i.getIntExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", v)) return
                Halo.post(IslandEvent("volume", Kind.VOLUME, "Volume", progress = v / audio.getStreamMaxVolume(s).coerceAtLeast(1).toFloat()))
            }
        }
    }

    private fun level(i: Intent) = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)

    private fun battery(i: Intent) {
        val pct = level(i); val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        if (pct != Halo.battery || plugged != Halo.plugged) { Halo.battery = pct; Halo.plugged = plugged; Halo.onEngine?.invoke() }
        if (pct != lastPct) { lastPct = pct; Halo.changed(); WidgetRefresh.battery(c) }
        if (plugged) return
        val step = listOf(5, 10, 20).firstOrNull { pct <= it } ?: return
        if (step < lastLow) {
            lastLow = step
            Halo.post(IslandEvent("power", Kind.BATTERY_LOW, tr("Batterie faible", "Low battery"), tr("$pct % restants", "$pct% left"), progress = pct / 100f, accent = Tint.RED,
                actions = listOf(IslandAction(tr("Économie d'énergie", "Power saving"), role = Role.NEUTRAL) { IslandController.launch(c, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) })))
        }
    }

    private var lastPct = -1

    private fun charging() {
        val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val plug = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0); if (plug == 0) return
        val pct = level(i); val left = c.getSystemService(BatteryManager::class.java).computeChargeTimeRemaining()
        val text = when {
            pct >= 100 -> tr("Batterie pleine", "Battery full")
            left > 0 -> tr("Pleine à ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(System.currentTimeMillis() + left))}", "Full at ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(System.currentTimeMillis() + left))}")
            plug == BatteryManager.BATTERY_PLUGGED_WIRELESS -> tr("Charge sans fil", "Wireless charging")
            else -> tr("Branché", "Plugged in")
        }
        Halo.post(IslandEvent("power", Kind.CHARGING, tr("En charge", "Charging"), text, progress = pct / 100f,
            actions = listOf(IslandAction(tr("Batterie", "Battery")) { IslandController.launch(c, Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) })))
    }

    private fun ringer() {
        val m = audio.ringerMode; if (m == ringer) return; ringer = m
        val (t, icon, col) = when (m) {
            AudioManager.RINGER_MODE_SILENT -> Triple(tr("Silencieux", "Silent"), R.drawable.ic_volume_off, Tint.RED)
            AudioManager.RINGER_MODE_VIBRATE -> Triple(tr("Vibreur", "Vibrate"), R.drawable.ic_vibration, Tint.ORANGE)
            else -> Triple(tr("Sonnerie", "Ring"), R.drawable.ic_notifications, Tint.WHITE)
        }
        Halo.post(IslandEvent("ringer", Kind.RINGER, t, accent = col, payload = icon))
    }

    private fun focus() {
        val f = nm.currentInterruptionFilter; val was = dnd > NotificationManager.INTERRUPTION_FILTER_ALL; val on = f > NotificationManager.INTERRUPTION_FILTER_ALL; dnd = f
        if (was != on) Halo.post(IslandEvent("focus", Kind.FOCUS, if (on) tr("Activé", "On") else tr("Désactivé", "Off"), accent = if (on) Tint.INDIGO else Tint.GREY))
    }

    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            if (!devicesSeen) { devicesSeen = true; return } // premier appel : appareils déjà là
            val dev = added.firstOrNull { it.isSink && it.type in EXTERNAL } ?: return
            val wired = dev.type !in WIRELESS
            val pct = if (wired) -1 else batteryOf(dev.address)
            Halo.post(IslandEvent("audio", Kind.BLUETOOTH, dev.productName?.toString().takeUnless { it.isNullOrBlank() || it == Build.MODEL } ?: tr("Écouteurs", "Headphones"), if (wired) tr("Branché", "Plugged in") else tr("Connecté", "Connected"),
                progress = if (pct in 0..100) pct / 100f else -1f, accent = if (pct >= 0) Tint.GREEN else 0, payload = R.drawable.ic_headphones))
        }
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) { if (removed.any { it.isSink && it.type in EXTERNAL }) Halo.remove("audio") }
    }

    private fun batteryOf(address: String): Int {
        if (Build.VERSION.SDK_INT >= 31 && c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return -1
        return runCatching {
            val dev = c.getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice(address)
            BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(dev) as Int
        }.getOrDefault(-1)
    }

    private fun signal(bars: Int, wifi: Boolean) { if (bars == Halo.signal && wifi == Halo.wifi) return; Halo.signal = bars; Halo.wifi = wifi; if (Prefs.motif > 0) Halo.onEngine?.invoke() }
    private fun net(t: String, icon: Int, col: Int) = Halo.post(IslandEvent("net", Kind.NETWORK, t, accent = col, payload = icon))
    private val lost = Runnable { if (!online && !offline) { offline = true; signal(0, false); if (screenOn) net(tr("Hors ligne", "Offline"), R.drawable.ic_wifi_off, Tint.ORANGE) } }
    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: Network) {
            val wifi = cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            Halo.ui.post { online = true; Halo.ui.removeCallbacks(lost); if (offline) { offline = false; if (screenOn) net(if (wifi) "Wi-Fi" else tr("En ligne", "Online"), R.drawable.ic_wifi, Tint.GREEN) } }
        }
        /** Android prévient quand la force change ; l'island ne se redessine que si le nombre de barres bouge. */
        override fun onCapabilitiesChanged(n: Network, k: NetworkCapabilities) {
            val wifi = k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI); val dbm = k.signalStrength
            val bars = if (dbm == NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED) 4 else if (wifi) (if (dbm >= -58) 4 else if (dbm >= -68) 3 else if (dbm >= -78) 2 else 1) else (if (dbm >= -90) 4 else if (dbm >= -102) 3 else if (dbm >= -112) 2 else 1)
            Halo.ui.post { signal(bars, wifi) }
        }
        // Une bascule Wi-Fi → 4G ne dure que quelques secondes : on ne la signale pas.
        override fun onLost(n: Network) { Halo.ui.post { online = false; Halo.ui.removeCallbacks(lost); Halo.ui.postDelayed(lost, 4000) } }
    }

    fun start() {
        val f = IntentFilter().apply {
            listOf(Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT, Intent.ACTION_DATE_CHANGED, Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, Intent.ACTION_BATTERY_CHANGED,
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED, AudioManager.RINGER_MODE_CHANGED_ACTION, NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED, Intent.ACTION_AIRPLANE_MODE_CHANGED,
                "android.media.VOLUME_CHANGED_ACTION").forEach(::addAction)
        }
        if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(receiver, f, Context.RECEIVER_EXPORTED) else c.registerReceiver(receiver, f)
        audio.registerAudioDeviceCallback(devices, Halo.ui)
        runCatching { c.getSystemService(CameraManager::class.java).registerTorchCallback(Torch.callback, Halo.ui) }
        runCatching { cm.registerDefaultNetworkCallback(network) }
        runCatching { pm.addThermalStatusListener(thermal) }
        onPower(screenOn)
    }

    fun stop() {
        runCatching { c.unregisterReceiver(receiver) }; audio.unregisterAudioDeviceCallback(devices); Halo.ui.removeCallbacks(lost)
        runCatching { c.getSystemService(CameraManager::class.java).unregisterTorchCallback(Torch.callback) }
        runCatching { cm.unregisterNetworkCallback(network) }; runCatching { pm.removeThermalStatusListener(thermal) }
    }

    private companion object {
        val WIRELESS = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26 /* BLE_HEADSET */, 27 /* BLE_SPEAKER */)
        val EXTERNAL = WIRELESS + setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET)
    }
}
