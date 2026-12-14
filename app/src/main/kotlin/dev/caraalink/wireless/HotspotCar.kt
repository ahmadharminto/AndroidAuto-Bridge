package dev.caraalink.wireless

import android.content.Context
import android.net.ConnectivityManager
import java.io.IOException
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * Finds a car that joined the phone's hotspot. Android gives apps no list of hotspot clients,
 * so every address on the hotspot's subnet is tried on [PORTS].
 */
object HotspotCar {
    /** [socket] is the connection that found the car, still open for the hello. */
    class Found(val host: String, val local: Inet4Address, val socket: Socket) {
        val port: Int get() = socket.port
    }

    /**
     * A car on a hotspot announces 10931 (seen on a Carbit head unit, where 10930 also accepts but
     * never answers), so 10930 is only for cars with nothing on 10931.
     */
    internal val PORTS = listOf(10931, CarHello.PORT)

    private val HOTSPOT_NAME = Regex("(ap|softap|swlan|wlan)\\d+")

    /** A Wi-Fi interface the phone isn't using to reach a network itself is the one it's sharing. */
    internal fun isHotspotInterface(name: String, networkInterfaces: Set<String>): Boolean =
        HOTSPOT_NAME.matches(name) && name !in networkInterfaces

    /** The other hosts of [own]'s /24; hotspot subnets are never wider. */
    internal fun neighbours(own: String): List<String> {
        val base = own.substringBeforeLast('.')
        return (1..254).map { "$base.$it" }.filter { it != own }
    }

    private fun hotspotAddresses(context: Context): List<Inet4Address> = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        val joined = cm.allNetworks.mapNotNull { cm.getLinkProperties(it)?.interfaceName }.toSet()
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && isHotspotInterface(it.name, joined) }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
    }.getOrDefault(emptyList())

    /**
     * Blocks for a few seconds. Null when the hotspot is off or no car is listening.
     * The hello must go out on the returned connection: one opened and dropped unused can leave a
     * car's port accepting but never answering.
     */
    fun find(context: Context): Found? {
        for (local in hotspotAddresses(context)) {
            val pool = Executors.newFixedThreadPool(32)
            try {
                val probes = neighbours(local.hostAddress ?: continue).map { host ->
                    Callable { connect(host, local)?.let { Found(host, local, it) } }
                }
                val found = pool.invokeAll(probes).mapNotNull { it.get() }
                found.drop(1).forEach { it.socket.close() }
                found.firstOrNull()?.let { return it }
            } finally {
                pool.shutdownNow()
            }
        }
        return null
    }

    private fun connect(host: String, local: Inet4Address): Socket? {
        for (port in PORTS) {
            val socket = Socket()
            try {
                socket.bind(InetSocketAddress(local, 0))
                socket.connect(InetSocketAddress(host, port), 700)
                return socket
            } catch (e: ConnectException) {
                socket.close() // refused: a host is there, so the next port is worth a try
            } catch (e: IOException) {
                socket.close()
                return null
            }
        }
        return null
    }

    /** A car that is switched off closes nothing, so ping is how its absence shows. */
    fun answersPing(host: String): Boolean = try {
        ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "3", host)
            .redirectOutput(ProcessBuilder.Redirect.to(java.io.File("/dev/null")))
            .redirectErrorStream(true)
            .start()
            .waitFor() == 0
    } catch (e: IOException) {
        false
    }
}
