package app.filesetu.transfer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Reactive local IPv4 interface monitor using ConnectivityManager.NetworkCallback
 * plus Hotspot/Tether state broadcasts so Wi-Fi and Pixel/Android Hotspot IPs update immediately.
 */
class NetworkMonitor(private val ctx: Context) {
    private val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _endpoints = MutableStateFlow(scanEndpoints())
    val endpoints: StateFlow<List<NetEndpoint>> = _endpoints.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onLost(network: Network) = refresh()
        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = refresh()
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = refresh()
    }

    private val tetherReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refresh()
        }
    }

    init {
        runCatching {
            val req = NetworkRequest.Builder()
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm?.registerNetworkCallback(req, callback)
        }
        runCatching {
            val filter = IntentFilter().apply {
                addAction("android.net.wifi.WIFI_AP_STATE_CHANGED")
                addAction("android.net.conn.TETHER_STATE_CHANGED")
            }
            ContextCompat.registerReceiver(ctx, tetherReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        }
    }

    fun refresh() {
        val list = scanEndpoints()
        if (list != _endpoints.value) {
            _endpoints.value = list
        }
    }

    fun scanEndpoints(): List<NetEndpoint> {
        val wifiClientHosts = collectWifiClientIpv4s()
        val result = mutableListOf<NetEndpoint>()
        val seen = mutableSetOf<String>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            for (ni in ifaces) {
                if (!ni.isUp || ni.isLoopback || ni.isVirtual) continue
                val name = ni.name.lowercase()
                if (name.startsWith("rmnet") || name.startsWith("ccmni") ||
                    name.startsWith("tun") || name.startsWith("ppp") ||
                    name.startsWith("dummy") || name.startsWith("lo")
                ) continue

                for (addr in ni.inetAddresses) {
                    if (addr !is Inet4Address || addr.isLoopbackAddress || addr.isLinkLocalAddress) continue
                    val host = addr.hostAddress ?: continue
                    if (!addr.isSiteLocalAddress) continue
                    if (!seen.add(host)) continue
                    val kind = classifyInterface(name, host, wifiClientHosts)
                    result += NetEndpoint(host = host, iface = ni.name, kind = kind)
                }
            }
        }
        return result.sortedWith(compareBy<NetEndpoint> { it.kind.ordinal }.thenBy { it.host })
    }

    private fun collectWifiClientIpv4s(): Set<String> {
        val manager = cm ?: return emptySet()
        val hosts = mutableSetOf<String>()
        runCatching {
            @Suppress("DEPRECATION")
            for (net in manager.allNetworks) {
                val caps = manager.getNetworkCapabilities(net) ?: continue
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
                val lp = manager.getLinkProperties(net) ?: continue
                for (la in lp.linkAddresses) {
                    val addr = la.address
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        addr.hostAddress?.let { hosts += it }
                    }
                }
            }
        }
        return hosts
    }

    private fun classifyInterface(
        lowerName: String,
        host: String,
        wifiClientHosts: Set<String>,
    ): EndpointKind = when {
        lowerName.startsWith("ap") ||
            lowerName.startsWith("softap") ||
            lowerName.startsWith("swlan") ||
            lowerName.contains("tether") ||
            host.startsWith("192.168.43.") ||
            host.startsWith("192.168.137.") -> EndpointKind.HOTSPOT
        lowerName.startsWith("rndis") ||
            lowerName.startsWith("usb") ||
            lowerName.startsWith("ncm") ||
            lowerName.startsWith("eth") -> EndpointKind.USB
        lowerName.startsWith("wlan") || lowerName.startsWith("wifi") -> {
            // On Pixel / Android 13-16, Hotspot runs on wlan1/wlan2 (or wlan0 when not a Wi-Fi client)
            if (host in wifiClientHosts) EndpointKind.WIFI
            else if (lowerName != "wlan0" || cm != null) EndpointKind.HOTSPOT
            else EndpointKind.WIFI
        }
        else -> EndpointKind.OTHER
    }
}
