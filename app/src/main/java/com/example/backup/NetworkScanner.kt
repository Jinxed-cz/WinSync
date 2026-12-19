package com.example.backup

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference
import javax.net.SocketFactory

data class DiscoveredHost(
    val ip: String,
    val hostname: String
)

data class ScanOutcome(
    val hosts: List<DiscoveredHost>,
    val scannedSubnet: String?,
    val localIp: String?,
    val isEmulatorSubnet: Boolean,
    val missingLocalNetworkPermission: Boolean = false,
    val sampleError: String? = null
)

object NetworkScanner {
    const val PERMISSION_ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

    fun hasLocalNetworkPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= 37) {
            ContextCompat.checkSelfPermission(
                context,
                PERMISSION_ACCESS_LOCAL_NETWORK
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    /**
     * Finds the active Wi-Fi or Ethernet Network even when a VPN or mobile data network is default.
     */
    @Suppress("DEPRECATION")
    fun findLanNetwork(context: Context): Network? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        val active = cm.activeNetwork
        val activeCaps = active?.let { cm.getNetworkCapabilities(it) }
        if (active != null && activeCaps != null &&
            (activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
        ) {
            return active
        }
        return cm.allNetworks.firstOrNull { net ->
            val caps = cm.getNetworkCapabilities(net) ?: return@firstOrNull false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }
    }

    fun getLanSocketFactory(context: Context): SocketFactory? {
        return findLanNetwork(context)?.socketFactory
    }

    /**
     * Wraps a SocketFactory so every TCP socket disables Nagle's algorithm and requests
     * larger kernel buffers, substantially improving SMB2/3 upload throughput over Wi-Fi.
     */
    fun tunedSocketFactory(base: SocketFactory): SocketFactory {
        return object : SocketFactory() {
            private fun tune(socket: Socket): Socket {
                runCatching { socket.tcpNoDelay = true }
                runCatching { socket.sendBufferSize = 2 * 1024 * 1024 }
                runCatching { socket.receiveBufferSize = 1024 * 1024 }
                return socket
            }

            override fun createSocket(): Socket = tune(base.createSocket())

            override fun createSocket(host: String?, port: Int): Socket =
                tune(base.createSocket(host, port))

            override fun createSocket(
                host: String?,
                port: Int,
                localHost: java.net.InetAddress?,
                localPort: Int
            ): Socket = tune(base.createSocket(host, port, localHost, localPort))

            override fun createSocket(host: java.net.InetAddress?, port: Int): Socket =
                tune(base.createSocket(host, port))

            override fun createSocket(
                address: java.net.InetAddress?,
                port: Int,
                localAddress: java.net.InetAddress?,
                localPort: Int
            ): Socket = tune(base.createSocket(address, port, localAddress, localPort))
        }
    }

    fun isEmulatorNatIp(ip: String?): Boolean {
        return ip != null && ip.startsWith("10.0.2.")
    }

    fun isOnWifi(context: Context): Boolean {
        if (findLanNetwork(context) != null) return true
        return runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence().any { iface ->
                iface.isUp && !iface.isLoopback &&
                    iface.inetAddresses.asSequence().any { it is Inet4Address && it.isSiteLocalAddress }
            }
        }.getOrDefault(false)
    }

    fun getLocalIpv4(context: Context): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val lanNet = findLanNetwork(context)
        val lanIp = lanNet?.let { cm?.getLinkProperties(it) }
            ?.linkAddresses
            ?.mapNotNull { it.address as? Inet4Address }
            ?.firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
            ?.hostAddress
        if (lanIp != null) return lanIp

        return runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback }
                .filterNot { it.name.startsWith("tun") || it.name.startsWith("ppp") || it.name.startsWith("rmnet") }
                .flatMap { it.inetAddresses.asSequence() }
                .mapNotNull { it as? Inet4Address }
                .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress
        }.getOrNull()
    }

    /**
     * Scans the current home LAN /24 subnet concurrently with socket factory fallback
     * (trying the LAN network socket factory first, then the default socket factory).
     */
    suspend fun scanForSmbHosts(context: Context): ScanOutcome = withContext(Dispatchers.IO) {
        if (!hasLocalNetworkPermission(context)) {
            return@withContext ScanOutcome(
                hosts = emptyList(),
                scannedSubnet = null,
                localIp = getLocalIpv4(context),
                isEmulatorSubnet = false,
                missingLocalNetworkPermission = true
            )
        }

        val localIp = getLocalIpv4(context)
            ?: return@withContext ScanOutcome(emptyList(), null, null, false)

        val isEmulator = isEmulatorNatIp(localIp)
        val prefix = localIp.substringBeforeLast('.')
        val subnetLabel = "$prefix.0/24"
        if (isEmulator) {
            return@withContext ScanOutcome(emptyList(), subnetLabel, localIp, true)
        }

        val lanFactory = getLanSocketFactory(context)
        val defaultFactory = SocketFactory.getDefault()
        val semaphore = Semaphore(48)
        val candidates = (1..254).map { "$prefix.$it" }.filter { it != localIp }
        val firstInterestingError = AtomicReference<String?>(null)

        val hosts = coroutineScope {
            candidates.map { ip ->
                async {
                    semaphore.withPermit {
                        val result = isPortOpenWithFallback(lanFactory, defaultFactory, ip, 445, 700)
                        if (result.first) {
                            val name = runCatching {
                                val resolved = Inet4Address.getByName(ip).canonicalHostName
                                if (resolved == ip) "Windows PC (SMB)" else resolved
                            }.getOrDefault("Windows PC (SMB)")
                            DiscoveredHost(ip = ip, hostname = name)
                        } else {
                            val err = result.second
                            if (err != null && !err.contains("timed out", ignoreCase = true) &&
                                !err.contains("EHOSTUNREACH", ignoreCase = true)
                            ) {
                                firstInterestingError.compareAndSet(null, err)
                            }
                            null
                        }
                    }
                }
            }.awaitAll().filterNotNull().sortedBy {
                it.ip.substringAfterLast('.').toIntOrNull() ?: 0
            }
        }

        ScanOutcome(
            hosts = hosts,
            scannedSubnet = subnetLabel,
            localIp = localIp,
            isEmulatorSubnet = false,
            missingLocalNetworkPermission = false,
            sampleError = firstInterestingError.get()
        )
    }

    fun probeHostPort(context: Context, host: String, port: Int, timeoutMs: Int = 2500): Boolean {
        if (!hasLocalNetworkPermission(context)) return false
        return isPortOpenWithFallback(
            lanFactory = getLanSocketFactory(context),
            defaultFactory = SocketFactory.getDefault(),
            host = host,
            port = port,
            timeoutMs = timeoutMs
        ).first
    }

    private fun isPortOpenWithFallback(
        lanFactory: SocketFactory?,
        defaultFactory: SocketFactory,
        host: String,
        port: Int,
        timeoutMs: Int
    ): Pair<Boolean, String?> {
        if (lanFactory != null) {
            val lanAttempt = runCatching {
                val socket = lanFactory.createSocket() as Socket
                socket.use { s ->
                    s.connect(InetSocketAddress(host, port), timeoutMs)
                }
                true
            }
            if (lanAttempt.isSuccess) return true to null
            val lanErr = lanAttempt.exceptionOrNull()
            // If LAN socket factory failed with a binding/permission error, retry with default socket factory
            val defaultAttempt = runCatching {
                val socket = defaultFactory.createSocket()
                socket.use { s ->
                    s.connect(InetSocketAddress(host, port), timeoutMs)
                }
                true
            }
            if (defaultAttempt.isSuccess) return true to null
            val msg = (defaultAttempt.exceptionOrNull() ?: lanErr)?.let {
                "${it.javaClass.simpleName}: ${it.message.orEmpty()}"
            }
            return false to msg
        } else {
            val attempt = runCatching {
                val socket = defaultFactory.createSocket()
                socket.use { s ->
                    s.connect(InetSocketAddress(host, port), timeoutMs)
                }
                true
            }
            if (attempt.isSuccess) return true to null
            val msg = attempt.exceptionOrNull()?.let {
                "${it.javaClass.simpleName}: ${it.message.orEmpty()}"
            }
            return false to msg
        }
    }
}
