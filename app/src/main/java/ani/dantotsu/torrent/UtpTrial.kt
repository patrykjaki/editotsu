package ani.dantotsu.torrent

import java.util.concurrent.ConcurrentHashMap

/**
 * Torrents that found nobody over TCP and get one try with uTP, while the user's setting stays
 * "TCP only". The engine has one switch for all torrents, so uTP is on as long as one of them
 * is in here.
 */
class UtpTrial {
    private val running: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** False when [hash] is having its try already. */
    fun begin(hash: String): Boolean = running.add(hash.uppercase())

    /** True when it had one. */
    fun end(hash: String): Boolean = running.remove(hash.uppercase())

    fun clear() = running.clear()

    fun isRunning(tcpOnly: Boolean, wifiOnly: Boolean, proxy: Boolean): Boolean =
        running.isNotEmpty() && allowed(tcpOnly, wifiOnly, proxy)

    companion object {
        /** Known addresses that didn't answer are asked again this soon, instead of after a minute. */
        const val RECONNECT_SECONDS = 3
        const val DEFAULT_RECONNECT_SECONDS = 60

        /**
         * Nothing to try when uTP is on anyway. Wi-Fi only and the proxy are promises about where
         * the traffic goes, which were only made for TCP connections.
         */
        fun allowed(tcpOnly: Boolean, wifiOnly: Boolean, proxy: Boolean): Boolean =
            tcpOnly && !wifiOnly && !proxy
    }
}
