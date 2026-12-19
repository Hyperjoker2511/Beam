package com.hyperjoker.beam.wifi

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.SupplicantState
import android.net.wifi.WifiInfo
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.hyperjoker.beam.data.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.Inet4Address
import java.util.Locale

/** One Wi-Fi network or phone hotspot seen by the TV. */
data class WifiNetwork(
    val ssid: String,
    val secured: Boolean,
    val signalLevel: Int,
    val saved: Boolean,
)

enum class WifiPhase { IDLE, SCANNING, JOINING, CONNECTED, FAILED }

/** All Wi-Fi, hotspot and join state shown on the Hotspot / Wi-Fi screen. */
data class WifiUiState(
    val networks: List<WifiNetwork> = emptyList(),
    val phase: WifiPhase = WifiPhase.IDLE,
    val busySsid: String? = null,
    val connectedSsid: String? = null,
    /** True when the box has a usable network, even if the SSID cannot be read. */
    val connected: Boolean = false,
    /** SSID when readable, otherwise "Connected" or "Ethernet". */
    val connectionName: String? = null,
    val message: String? = null,
    val rememberedSsid: String? = null,
    val hotspotStarting: Boolean = false,
    val hotspotRunning: Boolean = false,
    val hotspotSsid: String? = null,
    val hotspotPassword: String? = null,
    val hotspotMessage: String? = null,
)

/**
 * Wi-Fi scan, join, remembered-network auto-join and TV hotspot helper.
 *
 * - Android 8 and 9: WifiManager.addNetwork / saveConfiguration / enableNetwork.
 * - Android 10 and newer: the supported system add-network prompt
 *   (Settings.ACTION_WIFI_ADD_NETWORKS with a WifiNetworkSuggestion). The phone
 *   page checks the real connection and shows plain-English failure reasons.
 * - Android 13 and newer: a TV hotspot uses WifiManager.startLocalOnlyHotspot.
 *
 * All failures end with a plain-English message. Nothing here crashes the app.
 */
class WifiHotspotManager(
    context: Context,
    private val settings: SettingsRepository,
) {
    private val appContext = context.applicationContext
    private val wifi: WifiManager? =
        appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val connectivity: ConnectivityManager? =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val handler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(WifiUiState(rememberedSsid = settings.rememberedSsid))
    val state: StateFlow<WifiUiState> = _state.asStateFlow()

    private var receiverRegistered = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var joinTimeout: Runnable? = null
    private var scanTimeout: Runnable? = null
    private var hotspotReservation: WifiManager.LocalOnlyHotspotReservation? = null

    @Volatile
    private var closed = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (closed) return
            try {
                when (intent?.action) {
                    WifiManager.SCAN_RESULTS_AVAILABLE_ACTION -> {
                        cancelScanTimeout()
                        refreshScanResults(finished = true)
                    }
                    WifiManager.NETWORK_STATE_CHANGED_ACTION -> checkNow()
                    ConnectivityManager.CONNECTIVITY_ACTION -> refreshConnectionState()
                    WifiManager.SUPPLICANT_STATE_CHANGED_ACTION -> handleSupplicant(intent)
                    WifiManager.WIFI_STATE_CHANGED_ACTION -> handleWifiState(intent)
                }
            } catch (_: Exception) {
                // A broadcast must never crash the app.
            }
        }
    }

    init {
        registerReceiver()
        registerNetworkCallback()
        refreshConnectionState()
    }

    private fun registerReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            addAction(WifiManager.SUPPLICANT_STATE_CHANGED_ACTION)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(ConnectivityManager.CONNECTIVITY_ACTION)
        }
        runCatching {
            ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            receiverRegistered = true
        }
    }

    private fun registerNetworkCallback() {
        val manager = connectivity ?: return
        if (networkCallback != null) return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                handler.post { if (!closed) refreshConnectionState() }
            }

            override fun onLost(network: Network) {
                handler.post { if (!closed) refreshConnectionState() }
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                handler.post { if (!closed) refreshConnectionState() }
            }
        }
        runCatching {
            manager.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        }
    }

    // ------------------------------------------------------------ Permissions

    /** Permission needed to scan and join Wi-Fi on this Android version. */
    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun hasPermissions(): Boolean = requiredPermissions().all {
        appContext.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    private fun permissionDeniedMessage(): String =
        "Permission denied. Allow Nearby devices (or Location on older Android) for Beam in the TV settings, then try again."

    // ------------------------------------------------------------------ Scan

    fun scan() {
        val manager = wifi
        if (manager == null) {
            _state.update {
                it.copy(
                    phase = WifiPhase.FAILED,
                    networks = emptyList(),
                    message = "This TV does not have Wi-Fi. You can still use a cable or the phone hotspot guide.",
                )
            }
            return
        }
        if (!hasPermissions()) {
            _state.update { it.copy(phase = WifiPhase.FAILED, message = permissionDeniedMessage()) }
            return
        }
        if (_state.value.phase == WifiPhase.JOINING) return
        if (!manager.isWifiEnabled) {
            cancelScanTimeout()
            _state.update {
                it.copy(
                    phase = WifiPhase.IDLE,
                    networks = emptyList(),
                    message = "Wi-Fi is off on the TV. Turn on Wi-Fi in the TV settings, then tap Scan again.",
                )
            }
            return
        }

        val started = runCatching { manager.startScan() }.getOrDefault(false)
        if (!started) {
            val cached = readNetworks(manager)
            val active = readActiveConnection()
            _state.update {
                it.copy(
                    phase = WifiPhase.IDLE,
                    networks = cached,
                    connected = active.usable,
                    connectedSsid = if (active.usable) active.ssid else null,
                    connectionName = if (active.usable) active.displayName() else null,
                    message = if (cached.isEmpty()) {
                        "Wi-Fi scan did not start. Wait a few seconds, then tap Scan again. If the phone's hotspot is on, keep it near the TV."
                    } else {
                        null
                    },
                )
            }
            return
        }

        val active = readActiveConnection()
        _state.update {
            it.copy(
                phase = WifiPhase.SCANNING,
                message = null,
                connected = active.usable,
                connectedSsid = if (active.usable) active.ssid else null,
                connectionName = if (active.usable) active.displayName() else null,
            )
        }
        scheduleScanTimeout()
    }

    private fun scheduleScanTimeout() {
        cancelScanTimeout()
        if (closed) return
        val runnable = Runnable {
            scanTimeout = null
            if (_state.value.phase == WifiPhase.SCANNING) {
                refreshScanResults(finished = true, timedOut = true)
            }
        }
        scanTimeout = runnable
        handler.postDelayed(runnable, SCAN_TIMEOUT_MS)
    }

    private fun cancelScanTimeout() {
        scanTimeout?.let { handler.removeCallbacks(it) }
        scanTimeout = null
    }

    private fun refreshScanResults(finished: Boolean, timedOut: Boolean = false) {
        val manager = wifi ?: return
        val networks = readNetworks(manager)
        val current = currentSsid(manager)
        val active = readActiveConnection()
        _state.update { state ->
            val wasScanning = state.phase == WifiPhase.SCANNING
            var message = state.message
            if (finished && wasScanning) {
                message = when {
                    networks.isNotEmpty() -> null
                    timedOut -> "No Wi-Fi networks answered. Make sure the phone's hotspot is on and near the TV. If the hotspot name is hidden, type it by hand below."
                    locationServicesOff() ->
                        "No Wi-Fi networks found. Turn on Location in the TV settings, make sure the phone's hotspot is on, then tap Scan again."
                    else ->
                        "No Wi-Fi networks found. Make sure the phone's hotspot is on and near the TV. If the hotspot name is hidden, type it by hand below."
                }
            }
            state.copy(
                networks = networks,
                phase = if (wasScanning) WifiPhase.IDLE else state.phase,
                connected = active.usable,
                connectedSsid = if (active.usable) active.ssid else null,
                connectionName = if (active.usable) active.displayName() else null,
                rememberedSsid = settings.rememberedSsid,
                message = message,
            )
        }
    }

    private fun readNetworks(manager: WifiManager): List<WifiNetwork> {
        if (!hasPermissions()) return emptyList()
        val results = runCatching { manager.scanResults }.getOrNull().orEmpty()
        val configured = runCatching {
            manager.configuredNetworks?.mapNotNull { it.SSID?.trim('"') }?.toSet()
        }.getOrNull().orEmpty()
        val remembered = settings.rememberedSsid
        val best = HashMap<String, WifiNetwork>()

        for (result in results) {
            val ssid = normalizeSsid(result.SSID)
            if (ssid.isEmpty() || ssid == "<unknown ssid>") continue
            val capabilities = result.capabilities.orEmpty()
            val secured = SECURITY_WORDS.any { capabilities.contains(it, ignoreCase = true) }
            val saved = ssid == remembered || ssid in configured
            val candidate = WifiNetwork(ssid, secured, result.level, saved)
            val old = best[ssid]
            best[ssid] = if (old == null) {
                candidate
            } else {
                candidate.copy(saved = old.saved || candidate.saved)
                    .let { if (old.signalLevel > it.signalLevel) it.copy(signalLevel = old.signalLevel) else it }
            }
        }
        return best.values.sortedWith(
            compareByDescending<WifiNetwork> { it.saved }
                .thenByDescending { it.signalLevel }
                .thenBy { it.ssid.lowercase(Locale.ROOT) },
        )
    }

    private fun locationServicesOff(): Boolean = runCatching {
        val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (locationManager == null) {
            false
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            !locationManager.isLocationEnabled
        } else {
            @Suppress("DEPRECATION")
            !(locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
        }
    }.getOrDefault(false)

    // ------------------------------------------------------------------ Join

    /**
     * Joins [ssidRaw] with [password]. The UI must show the one-time "allow"
     * warning before calling this the first time.
     */
    fun join(ssidRaw: String, password: String) {
        val ssid = normalizeSsid(ssidRaw)
        if (ssid.isEmpty()) {
            _state.update { it.copy(phase = WifiPhase.FAILED, message = "Type the Wi-Fi name first.") }
            return
        }
        val manager = wifi
        if (manager == null) {
            fail(ssid, "This TV does not have Wi-Fi.")
            return
        }
        if (!hasPermissions()) {
            fail(ssid, permissionDeniedMessage())
            return
        }
        if (password.isNotEmpty() && password.length < 8 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            fail(
                ssid,
                "The password is too short. Wi-Fi passwords have at least 8 letters or numbers. Check the password on the phone's hotspot.",
            )
            return
        }
        if (!manager.isWifiEnabled && !enableWifiIfPossible(manager)) {
            fail(ssid, "Wi-Fi is off on the TV. Turn on Wi-Fi in the TV settings, then try again.")
            return
        }

        cancelJoinTimeout()
        _state.update { it.copy(phase = WifiPhase.JOINING, busySsid = ssid, message = null) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            joinModern(ssid, password)
        } else {
            joinLegacy(manager, ssid, password)
        }
    }

    @Suppress("DEPRECATION")
    private fun enableWifiIfPossible(manager: WifiManager): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return false
        val enabled = runCatching { manager.isWifiEnabled = true }.isSuccess
        if (enabled) {
            _state.update { it.copy(phase = WifiPhase.FAILED, busySsid = null, message = "Wi-Fi is turning on. Wait a few seconds, then tap Join again.") }
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun joinLegacy(manager: WifiManager, ssid: String, password: String) {
        try {
            val quotedSsid = quoteWifiValue(ssid)
            val config = WifiConfiguration().apply {
                SSID = quotedSsid
                if (password.isEmpty()) {
                    allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
                } else {
                    preSharedKey = quoteWifiValue(password)
                    allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK)
                }
            }
            val configured = runCatching { manager.configuredNetworks }.getOrNull().orEmpty()
            val existing = configured.firstOrNull { it.SSID == quotedSsid }
            val networkId = try {
                if (existing != null) {
                    config.networkId = existing.networkId
                    manager.updateNetwork(config)
                } else {
                    manager.addNetwork(config)
                }
            } catch (e: SecurityException) {
                fail(ssid, permissionDeniedMessage())
                return
            }
            if (networkId == -1) {
                fail(
                    ssid,
                    "The TV could not save \"$ssid\". Open the TV's Wi-Fi settings once, then try again. The TV maker may block apps from joining Wi-Fi.",
                )
                return
            }
            runCatching { manager.saveConfiguration() }
            runCatching { manager.disconnect() }
            val enabled = runCatching { manager.enableNetwork(networkId, true) }.getOrDefault(false)
            runCatching { manager.reconnect() }
            if (!enabled) {
                fail(ssid, "The TV could not connect to \"$ssid\". Open the TV's Wi-Fi settings once, then try again.")
                return
            }
            scheduleJoinTimeout(
                ssid,
                "The TV could not join \"$ssid\". The password may be wrong, or the signal may be weak. Move the TV closer and try again.",
            )
        } catch (e: SecurityException) {
            fail(ssid, permissionDeniedMessage())
        } catch (e: Exception) {
            fail(
                ssid,
                "The TV could not join \"$ssid\". Open the TV's Wi-Fi settings once, or use the phone hotspot guide below.",
            )
        }
    }

    private fun joinModern(ssid: String, password: String) {
        try {
            val builder = WifiNetworkSuggestion.Builder().setSsid(ssid)
            if (password.isNotEmpty()) builder.setWpa2Passphrase(password)
            val suggestion = builder.build()
            val intent = Intent(Settings.ACTION_WIFI_ADD_NETWORKS).apply {
                putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, arrayListOf(suggestion))
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                appContext.startActivity(intent)
                _state.update {
                    it.copy(
                        message = "Accept the TV's Wi-Fi prompt to join \"$ssid\". This is a one-time allow. If no prompt appears, join \"$ssid\" in the TV's Wi-Fi settings.",
                    )
                }
                scheduleJoinTimeout(
                    ssid,
                    "The TV did not join \"$ssid\". If the allow prompt did not appear, join \"$ssid\" in the TV's Wi-Fi settings, then come back to Beam.",
                )
            } catch (_: ActivityNotFoundException) {
                openWifiSettings(ssid)
            } catch (_: SecurityException) {
                openWifiSettings(ssid)
            }
        } catch (e: IllegalArgumentException) {
            fail(
                ssid,
                "The password for \"$ssid\" is not valid. Wi-Fi passwords usually have 8 to 63 letters or numbers.",
            )
        } catch (e: SecurityException) {
            fail(ssid, permissionDeniedMessage())
        } catch (e: Exception) {
            fail(
                ssid,
                "The TV could not open its Wi-Fi prompt. Open the TV's Wi-Fi settings and join \"$ssid\" there.",
            )
        }
    }

    private fun openWifiSettings(ssid: String) {
        try {
            appContext.startActivity(
                Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            _state.update {
                it.copy(
                    message = "Pick \"$ssid\" in the TV's Wi-Fi settings and enter the password. This is a one-time allow.",
                )
            }
            scheduleJoinTimeout(
                ssid,
                "The TV did not join \"$ssid\". Join \"$ssid\" in the TV's Wi-Fi settings, then come back to Beam.",
            )
        } catch (e: Exception) {
            fail(
                ssid,
                "The TV could not open Wi-Fi settings. Join the phone hotspot from the TV settings, then come back to Beam.",
            )
        }
    }

    private fun scheduleJoinTimeout(ssid: String, reason: String) {
        cancelJoinTimeout()
        if (closed) return
        val runnable = Runnable {
            joinTimeout = null
            val state = _state.value
            if (state.phase == WifiPhase.JOINING && state.busySsid == ssid) {
                fail(ssid, reason)
            }
        }
        joinTimeout = runnable
        handler.postDelayed(runnable, JOIN_TIMEOUT_MS)
    }

    private fun cancelJoinTimeout() {
        joinTimeout?.let { handler.removeCallbacks(it) }
        joinTimeout = null
    }

    private fun handleSupplicant(intent: Intent) {
        val error = intent.getIntExtra(WifiManager.EXTRA_SUPPLICANT_ERROR, -1)
        if (error == WifiManager.ERROR_AUTHENTICATING) {
            val current = _state.value
            val ssid = current.busySsid
            if (current.phase == WifiPhase.JOINING && ssid != null) {
                fail(
                    ssid,
                    "Wrong password for \"$ssid\". Check the password on the phone's hotspot and try again.",
                )
                return
            }
        }
        checkNow()
    }

    private fun handleWifiState(intent: Intent) {
        val wifiState = intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN)
        if (wifiState == WifiManager.WIFI_STATE_DISABLED) {
            val current = _state.value
            if (current.phase == WifiPhase.JOINING && current.busySsid != null) {
                fail(
                    current.busySsid,
                    "Wi-Fi was turned off on the TV. Turn it on in the TV settings and try again.",
                )
            } else {
                _state.update {
                    it.copy(
                        connected = false,
                        connectedSsid = null,
                        connectionName = null,
                    )
                }
            }
        }
    }

    private fun onConnected(ssid: String) {
        cancelJoinTimeout()
        settings.rememberedSsid = ssid
        _state.update {
            it.copy(
                phase = WifiPhase.CONNECTED,
                connected = true,
                busySsid = null,
                connectedSsid = ssid,
                connectionName = ssid,
                message = "Connected to \"$ssid\".",
                rememberedSsid = ssid,
            )
        }
    }

    private fun fail(ssid: String, reason: String) {
        cancelJoinTimeout()
        _state.update {
            it.copy(
                phase = WifiPhase.FAILED,
                busySsid = ssid,
                message = reason,
                networks = it.networks,
            )
        }
    }

    /** Reads the real connection state. Call on screen resume and on network broadcasts. */
    fun checkNow() {
        refreshConnectionState()
    }

    private data class ActiveConnection(
        val usable: Boolean,
        val wifi: Boolean,
        val ethernet: Boolean,
        val ssid: String?,
    ) {
        fun displayName(): String = ssid ?: when {
            wifi -> "Connected"
            ethernet -> "Ethernet"
            else -> "Connected"
        }
    }

    private fun refreshConnectionState() {
        if (closed) return
        val active = readActiveConnection()
        val state = _state.value
        if (active.usable) {
            val joining = state.phase == WifiPhase.JOINING && state.busySsid != null
            val matchedBusy = joining && (active.ssid == null || active.ssid == state.busySsid)
            var newPhase = state.phase
            var newMessage = state.message
            var newBusy = state.busySsid
            if (matchedBusy) {
                cancelJoinTimeout()
                val joinedSsid = active.ssid ?: state.busySsid
                if (!joinedSsid.isNullOrBlank()) settings.rememberedSsid = joinedSsid
                newPhase = WifiPhase.CONNECTED
                newBusy = null
                newMessage = if (active.ssid != null) "Connected to \"${active.ssid}\"." else "Connected."
            } else if (state.phase == WifiPhase.FAILED) {
                newPhase = WifiPhase.IDLE
                newBusy = null
                newMessage = null
            }
            _state.update {
                it.copy(
                    connected = true,
                    connectedSsid = active.ssid,
                    connectionName = active.displayName(),
                    rememberedSsid = settings.rememberedSsid,
                    phase = newPhase,
                    busySsid = newBusy,
                    message = newMessage,
                )
            }
        } else {
            _state.update {
                val wasConnected = it.connected || it.phase == WifiPhase.CONNECTED
                it.copy(
                    connected = false,
                    connectedSsid = null,
                    connectionName = null,
                    phase = if (it.phase == WifiPhase.CONNECTED) WifiPhase.IDLE else it.phase,
                    message = if (wasConnected) "No usable Wi-Fi or network connection." else it.message,
                )
            }
        }
    }

    private fun readActiveConnection(): ActiveConnection {
        val manager = connectivity
        if (manager != null) {
            val network = runCatching { manager.activeNetwork }.getOrNull()
            val caps = if (network != null) {
                runCatching { manager.getNetworkCapabilities(network) }.getOrNull()
            } else {
                null
            }
            if (network != null && caps != null) {
                val wifiTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                val ethernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                val link = runCatching { manager.getLinkProperties(network) }.getOrNull()
                val hasIpv4 = link?.linkAddresses?.any { linkAddress ->
                    val address = linkAddress.address
                    address is Inet4Address && !address.isLoopbackAddress && !address.isLinkLocalAddress
                } == true
                // A local Wi-Fi or Ethernet link with an IPv4 address is enough for Beam,
                // even when the router has no internet access.
                val usable = hasIpv4 || validated || (hasInternet && (wifiTransport || ethernet))
                if (usable) {
                    val wifiManager = wifi
                    val ssid = if (wifiManager != null) readSsid(wifiManager, caps) else null
                    return ActiveConnection(true, wifiTransport, ethernet, ssid)
                }
            }
        }

        // Older Android (or a box without ConnectivityManager data): check WifiManager.
        val legacy = wifi
        if (legacy != null && runCatching { legacy.isWifiEnabled }.getOrDefault(false)) {
            val info = runCatching { legacy.connectionInfo }.getOrNull()
            if (info != null && info.supplicantState == SupplicantState.COMPLETED) {
                val ssid = normalizeSsid(info.ssid).takeIf { it.isNotEmpty() && it != "<unknown ssid>" }
                return ActiveConnection(true, true, false, ssid)
            }
        }
        return ActiveConnection(false, false, false, null)
    }

    private fun readSsid(manager: WifiManager, caps: NetworkCapabilities?): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val transportInfo = runCatching { caps?.transportInfo }.getOrNull() as? WifiInfo
            val fromCaps = normalizeSsid(transportInfo?.ssid)
            if (fromCaps.isNotEmpty() && fromCaps != "<unknown ssid>") return fromCaps
        }
        if (hasPermissions()) {
            val info = runCatching { manager.connectionInfo }.getOrNull()
            if (info != null && (info.supplicantState == SupplicantState.COMPLETED || info.networkId != -1)) {
                val fromWifi = normalizeSsid(info.ssid)
                if (fromWifi.isNotEmpty() && fromWifi != "<unknown ssid>") return fromWifi
            }
        }
        // Android 10+ hides the SSID without location permission or location services.
        return null
    }

    // -------------------------------------------------- Remembered auto-join

    /**
     * Tries to join the remembered SSID without showing a prompt. Called when
     * Receive mode opens. On Android 10+ the system keeps the suggestion and
     * joins it when it is in range; on Android 8/9 the saved configuration is
     * enabled again here.
     */
    fun autoJoinRemembered() {
        val ssid = settings.rememberedSsid ?: return
        val manager = wifi ?: return
        if (closed) return
        if (_state.value.connected || readActiveConnection().usable) {
            refreshConnectionState()
            return
        }
        if (!hasPermissions()) return

        val current = currentSsid(manager)
        if (current == ssid) {
            onConnected(ssid)
            return
        }
        if (!manager.isWifiEnabled) return
        if (_state.value.phase == WifiPhase.JOINING) return

        val configured = runCatching {
            manager.configuredNetworks?.firstOrNull { it.SSID?.trim('"') == ssid }
        }.getOrNull()
        if (configured != null) {
            try {
                @Suppress("DEPRECATION")
                val enabled = manager.enableNetwork(configured.networkId, true)
                @Suppress("DEPRECATION")
                runCatching { manager.reconnect() }
                if (enabled) {
                    _state.update {
                        it.copy(
                            phase = WifiPhase.JOINING,
                            busySsid = ssid,
                            message = "Joining the saved network \"$ssid\"...",
                        )
                    }
                    scheduleJoinTimeout(
                        ssid,
                        "The TV could not join the saved network \"$ssid\" automatically. Open Hotspot / Wi-Fi and join it again.",
                    )
                }
            } catch (_: SecurityException) {
                // Best effort only. The owner can join from the Hotspot / Wi-Fi screen.
            }
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            _state.update {
                it.copy(
                    phase = WifiPhase.FAILED,
                    busySsid = ssid,
                    message = "The saved network \"$ssid\" is not in the TV's Wi-Fi list any more. Open Hotspot / Wi-Fi and join it again.",
                )
            }
        }
        // Android 10+: the system keeps the suggestion the owner allowed once
        // and joins it automatically when the hotspot is in range.
    }

    // ----------------------------------------------------------- TV hotspot

    fun startTvHotspot() {
        val manager = wifi
        if (manager == null) {
            _state.update {
                it.copy(
                    hotspotStarting = false,
                    hotspotRunning = false,
                    hotspotMessage = "This TV does not have Wi-Fi, so it cannot share a hotspot. Use the phone hotspot guide below.",
                )
            }
            return
        }
        if (!hasPermissions()) {
            _state.update {
                it.copy(
                    hotspotStarting = false,
                    hotspotRunning = false,
                    hotspotMessage = "Permission denied. Allow Nearby devices (or Location on older Android) for Beam in the TV settings, or use the phone hotspot guide below.",
                )
            }
            return
        }
        val current = _state.value
        if (current.hotspotStarting || current.hotspotRunning) return

        _state.update {
            it.copy(
                hotspotStarting = true,
                hotspotSsid = null,
                hotspotPassword = null,
                hotspotMessage = "Starting the TV hotspot...",
            )
        }
        try {
            manager.startLocalOnlyHotspot(
                object : WifiManager.LocalOnlyHotspotCallback() {
                    override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation) {
                        if (closed) {
                            runCatching { reservation.close() }
                            return
                        }
                        runCatching { hotspotReservation?.close() }
                        hotspotReservation = reservation
                        val ssid: String
                        val password: String
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val config = reservation.softApConfiguration
                            ssid = config.ssid.orEmpty()
                            password = config.passphrase.orEmpty()
                        } else {
                            @Suppress("DEPRECATION")
                            val config = reservation.wifiConfiguration
                            ssid = config?.SSID?.trim('"').orEmpty()
                            @Suppress("DEPRECATION")
                            password = config?.preSharedKey?.trim('"').orEmpty()
                        }
                        _state.update {
                            it.copy(
                                hotspotStarting = false,
                                hotspotRunning = true,
                                hotspotSsid = ssid,
                                hotspotPassword = password,
                                hotspotMessage = "TV hotspot is on. On the phone, open Wi-Fi settings, join \"$ssid\", then open the Beam page.",
                            )
                        }
                    }

                    override fun onFailed(reason: Int) {
                        _state.update {
                            it.copy(
                                hotspotStarting = false,
                                hotspotRunning = false,
                                hotspotSsid = null,
                                hotspotPassword = null,
                                hotspotMessage = tvHotspotFailure(reason),
                            )
                        }
                    }

                    override fun onStopped() {
                        hotspotReservation = null
                        _state.update {
                            it.copy(
                                hotspotStarting = false,
                                hotspotRunning = false,
                                hotspotSsid = null,
                                hotspotPassword = null,
                                hotspotMessage = "The TV hotspot is off.",
                            )
                        }
                    }
                },
                Handler(Looper.getMainLooper()),
            )
        } catch (e: SecurityException) {
            _state.update {
                it.copy(
                    hotspotStarting = false,
                    hotspotRunning = false,
                    hotspotMessage = "Permission denied. Allow Nearby devices (or Location on older Android) for Beam in the TV settings, or use the phone hotspot guide below.",
                )
            }
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    hotspotStarting = false,
                    hotspotRunning = false,
                    hotspotMessage = "This TV could not start its own hotspot. Use the phone hotspot guide below.",
                )
            }
        }
    }

    fun stopTvHotspot() {
        runCatching { hotspotReservation?.close() }
        hotspotReservation = null
        _state.update {
            it.copy(
                hotspotStarting = false,
                hotspotRunning = false,
                hotspotSsid = null,
                hotspotPassword = null,
                hotspotMessage = null,
            )
        }
    }

    private fun tvHotspotFailure(reason: Int): String = when (reason) {
        WifiManager.LocalOnlyHotspotCallback.ERROR_INCOMPATIBLE_MODE ->
            "This TV cannot start a hotspot right now. Check that Wi-Fi is on, or use the phone hotspot guide below."
        WifiManager.LocalOnlyHotspotCallback.ERROR_NO_CHANNEL ->
            "No free Wi-Fi channel for the TV hotspot. Try again in a moment, or use the phone hotspot guide below."
        WifiManager.LocalOnlyHotspotCallback.ERROR_TETHERING_DISALLOWED ->
            "This TV is not allowed to share a hotspot. Use the phone hotspot guide below."
        else ->
            "This TV could not start its own hotspot. The TV maker may block hotspots, or permission may be off. Use the phone hotspot guide below."
    }

    // ----------------------------------------------------------- Lifecycle

    fun close() {
        closed = true
        cancelJoinTimeout()
        cancelScanTimeout()
        runCatching { hotspotReservation?.close() }
        hotspotReservation = null
        networkCallback?.let { callback ->
            runCatching { connectivity?.unregisterNetworkCallback(callback) }
        }
        networkCallback = null
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(receiver) }
            receiverRegistered = false
        }
    }

    private fun currentSsid(manager: WifiManager): String? {
        if (!hasPermissions()) return null
        return runCatching {
            val info = manager.connectionInfo ?: return null
            if (info.supplicantState != SupplicantState.COMPLETED) return null
            if (info.networkId == -1) return null
            val ssid = normalizeSsid(info.ssid)
            if (ssid.isEmpty() || ssid == "<unknown ssid>") null else ssid
        }.getOrNull()
    }

    private fun normalizeSsid(raw: String?): String =
        raw.orEmpty().trim().trim('"').trim()

    private fun quoteWifiValue(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    companion object {
        private const val SCAN_TIMEOUT_MS = 10_000L
        private const val JOIN_TIMEOUT_MS = 60_000L
        private val SECURITY_WORDS = listOf("WPA", "WEP", "SAE", "EAP", "PSK", "OWE")
    }
}
