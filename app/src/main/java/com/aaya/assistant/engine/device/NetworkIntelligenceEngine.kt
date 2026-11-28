package com.aaya.assistant.engine.device

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.aaya.assistant.AayaApplication
import com.aaya.assistant.data.local.PreferenceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class NetworkIntelState(
    val transport: String = "Checking...", // Wi-Fi, Cellular, Offline
    val isInternetValidated: Boolean = true,
    val isWeakOrPoor: Boolean = false,
    val downstreamKbps: Int = 0,
    val weakEventsCount: Int = 0,
    val recentWeakEvents: List<String> = emptyList()
)

object NetworkIntelligenceEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(NetworkIntelState())
    val state: StateFlow<NetworkIntelState> = _state.asStateFlow()

    private var isMonitoring = false
    private var wasPoorNotified = false
    private var debounceJob: Job? = null
    private val weakLogs = mutableListOf<String>()

    fun startMonitoring(context: Context) {
        if (isMonitoring) return
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return
        isMonitoring = true

        // Seed initial state
        refreshCurrentStatus(context)

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                refreshCurrentStatus(context)
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                evaluateCapabilities(context, capabilities)
            }

            override fun onLost(network: Network) {
                refreshCurrentStatus(context)
            }
        }
        try {
            cm.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
            isMonitoring = false
        }
    }

    fun refreshCurrentStatus(context: Context): NetworkIntelState {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val active = cm?.activeNetwork
        val caps = if (active != null) cm.getNetworkCapabilities(active) else null
        return evaluateCapabilities(context, caps)
    }

    private fun evaluateCapabilities(context: Context, caps: NetworkCapabilities?): NetworkIntelState {
        val prefs = PreferenceManager(context)
        val transport = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Connected"
        }

        val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val downstream = caps?.linkDownstreamBandwidthKbps ?: 0
        // Note: Signal bars and actual internet throughput are distinct;
        // we flag poor connectivity when unvalidated or downstream < 350 kbps.
        val isPoor = caps == null || !validated || (downstream in 1..349)

        if (isPoor) {
            if (prefs.networkMonitorEnabled && !wasPoorNotified && debounceJob == null) {
                debounceJob = scope.launch {
                    delay(15_000L) // Confirm prolonged weak/offline state (15s)
                    val latest = refreshCurrentStatus(context)
                    if (latest.isWeakOrPoor && !wasPoorNotified) {
                        wasPoorNotified = true
                        if (prefs.networkLocalHistoryEnabled) {
                            val time = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
                            weakLogs.add(0, "$time • ${latest.transport} (Poor / Unvalidated)")
                            if (weakLogs.size > 15) weakLogs.removeAt(weakLogs.lastIndex)
                        }
                        AayaApplication.instance.showSystemNotification(
                            "📶 Weak Network Detected",
                            "Connectivity is poor (${latest.transport}). Calls or streams may lag."
                        )
                    }
                    debounceJob = null
                }
            }
        } else {
            debounceJob?.cancel()
            debounceJob = null
            if (wasPoorNotified && prefs.networkMonitorEnabled) {
                wasPoorNotified = false
                AayaApplication.instance.showSystemNotification(
                    "✅ Network Recovered",
                    "Internet connectivity is back to normal ($transport)."
                )
            }
        }

        val updated = NetworkIntelState(
            transport = transport,
            isInternetValidated = validated,
            isWeakOrPoor = isPoor,
            downstreamKbps = downstream,
            weakEventsCount = weakLogs.size,
            recentWeakEvents = weakLogs.toList()
        )
        _state.value = updated
        return updated
    }
}
