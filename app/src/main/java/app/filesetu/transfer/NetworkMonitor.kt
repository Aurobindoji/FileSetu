package app.filesetu.transfer

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Reactive local IPv4 interface monitor using ConnectivityManager.NetworkCallback
 * instead of a 3-second UI polling loop.
 */
class NetworkMonitor(private val ctx: Context) {
    private val _endpoints = MutableStateFlow(scanEndpoints())
    val endpoints: StateFlow<List<NetEndpoint>> = _endpoints.asStateFlow()

    private val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onLost(network: Network) = refresh()
        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = refresh()
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = refresh()
    }

    init {
        runCatching {
            val req = NetworkRequest.Builder()
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm?.registerNetworkCallback(req, callback)
        }
    }

    fun refresh() {
        val list = scanEndpoints()
        if (list != _endpoints.value) {
            _endpoints.value = list
        }
    }

    fun scanEndpoints(): List<NetEndpoint> {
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
                    val kind = classifyInterface(name, host)
                    result += NetEndpoint(host = host, iface = ni.name, kind = kind)
                }
            }
        }
        return result.sortedWith(compareBy<NetEndpoint> { it.kind.ordinal }.thenBy { it.host })
    }

    private fun classifyInterface(lowerName: String, host: String): EndpointKind = when {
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
        lowerName.startsWith("wlan") || lowerName.startsWith("wifi") -> EndpointKind.WIFI
        else -> EndpointKind.OTHER
    }
}
