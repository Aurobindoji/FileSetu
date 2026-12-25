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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** The addresses at which a PC can reach the phone now: hotspot, USB tethering, Wi-Fi. */
class NetworkMonitor(ctx: Context, scope: CoroutineScope) {
    private val cm = ctx.getSystemService(ConnectivityManager::class.java)
    private val _endpoints = MutableStateFlow(emptyList<NetEndpoint>())
    val endpoints: StateFlow<List<NetEndpoint>> = _endpoints.asStateFlow()

    /** Many network events come at once; one look after them is enough, and never on the main thread. */
    private val wake = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch { for (x in wake) _endpoints.value = scan() }
        refresh()
        runCatching {
            val any = NetworkRequest.Builder().removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
            cm.registerNetworkCallback(any, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = refresh()
                override fun onLost(network: Network) = refresh()
                override fun onLinkPropertiesChanged(network: Network, p: LinkProperties) = refresh()
            })
        }
        runCatching {
            // The phone's own hotspot is no "network" for the callback above.
            val filter = IntentFilter("android.net.wifi.WIFI_AP_STATE_CHANGED").apply { addAction("android.net.conn.TETHER_STATE_CHANGED") }
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) = refresh()
            }
            ContextCompat.registerReceiver(ctx, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        }
    }

    fun refresh() {
        wake.trySend(Unit)
    }

    fun scan(): List<NetEndpoint> = runCatching {
        val wifi = wifiAddresses()
        NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { ni -> ni.inetAddresses.asSequence().filter(::reachable).map { ni.name to it.hostAddress.orEmpty() } }
            .distinctBy { it.second }
            .mapNotNull { (iface, host) -> kindOf(iface.lowercase(), host, host in wifi)?.let { NetEndpoint(host, iface, it) } }
            .sortedWith(compareBy({ it.kind }, { it.host }))
            .toList()
    }.getOrDefault(emptyList())

    private fun reachable(a: InetAddress) = a is Inet4Address && !a.isLoopbackAddress && !a.isLinkLocalAddress && !a.isAnyLocalAddress

    @Suppress("DEPRECATION")
    private fun wifiAddresses(): Set<String> = cm.allNetworks
        .filter { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
        .flatMap { cm.getLinkProperties(it)?.linkAddresses.orEmpty() }
        .mapNotNull { it.address.hostAddress }
        .toSet()

    companion object {
        private val MOBILE = listOf("rmnet", "ccmni", "pdp", "wwan", "v4-", "clat", "tun", "ppp", "ipsec", "wg", "dummy")

        /**
         * What an interface is, or null for mobile data and VPN, where no PC can be. Any address
         * counts, not only 192.168.x.x: some offices use other ones.
         */
        internal fun kindOf(iface: String, host: String, isWifiClient: Boolean): EndpointKind? = when {
            isWifiClient -> EndpointKind.WIFI
            MOBILE.any(iface::startsWith) -> null
            listOf("ap", "softap", "swlan", "wlan", "wifi").any(iface::startsWith) || "tether" in iface -> EndpointKind.HOTSPOT
            listOf("rndis", "usb", "ncm", "eth").any(iface::startsWith) -> EndpointKind.USB
            host.startsWith("192.168.43.") -> EndpointKind.HOTSPOT
            else -> EndpointKind.OTHER
        }
    }
}
