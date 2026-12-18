package com.example.safetyfirst.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.safetyfirst.MainActivity
import com.example.safetyfirst.data.EventStore
import com.example.safetyfirst.feeds.FeedRepository
import com.example.safetyfirst.feeds.FeedUpdateWorker
import com.example.safetyfirst.threat.Action
import com.example.safetyfirst.threat.ThreatEngine
import com.example.safetyfirst.ui.AppPrefs
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * A local, DNS-only VPN. Nothing leaves the phone except normal DNS queries.
 *
 * Android is told our VPN has a DNS server at [DNS_ADDRESS], and that only that
 * one address is routed into the VPN. So apps send their DNS lookups to us, while
 * all other traffic goes straight to the internet as usual (no slowdown, no server).
 * For every lookup we ask ThreatEngine: blocked domains get a "no such domain"
 * answer, everything else is forwarded to a real DNS resolver.
 */
class SafetyFirstVpnService : VpnService() {

    companion object {
        private const val TAG = "SafetyFirstVpn"
        const val ACTION_START = "com.example.safetyfirst.action.START"
        const val ACTION_STOP = "com.example.safetyfirst.action.STOP"

        private const val VPN_ADDRESS = "10.111.222.1"
        private const val DNS_ADDRESS = "10.111.222.2"

        // Used only if the network's own DNS servers can't be found.
        // Quad9 is free, privacy-focused, and blocks malware on its own as well.
        private val FALLBACK_DNS = listOf("9.9.9.9", "149.112.112.112")

        private const val CHANNEL_ID = "safetyfirst_vpn_channel"
        private const val FOREGROUND_ID = 1

        fun start(context: Context) {
            val intent = Intent(context, SafetyFirstVpnService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, SafetyFirstVpnService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }

    private var vpnInterface: ParcelFileDescriptor? = null
    private var reader: Thread? = null
    private var workers: ExecutorService? = null
    @Volatile private var upstream: List<InetAddress> = emptyList()
    // Index into the server list of the last resolver that answered; tried first next time.
    @Volatile private var preferred = 0
    // Start and stop happen on different threads; this keeps them from overlapping.
    private val lifecycleLock = Any()
    private val outputLock = Any()
    private var output: FileOutputStream? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
            updateUpstream(lp)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A null intent or the system VpnService action means Android (re)started us,
        // e.g. for "Always-on VPN"; treat that like a normal start.
        if (intent?.action == ACTION_STOP) {
            AppPrefs.setVpnWanted(this, false)
            shutdown()
            ThreatNotifier.connectionUpdate(this, "Protection turned off")
            stopSelf()
            return START_NOT_STICKY
        }
        AppPrefs.setVpnWanted(this, true)
        startForegroundNotification()
        // Loading the model and blocklists takes a moment; never do it on the main thread.
        Thread({ synchronized(lifecycleLock) { if (vpnInterface == null) startVpn() } }, "vpn-start").start()
        return START_STICKY
    }

    private fun startVpn() {
        VpnState.setStatus(VpnState.Status.STARTING)
        ThreatEngine.init(this)
        FeedRepository.loadCached(this)
        if (!FeedRepository.hasAnyData(this)) FeedUpdateWorker.runNow(this)

        val cm = getSystemService(ConnectivityManager::class.java)
        cm.activeNetwork?.let { cm.getLinkProperties(it) }?.let(::updateUpstream)
        // Our own app is excluded from the VPN, so its "default network" is the real one.
        cm.registerDefaultNetworkCallback(networkCallback)

        val configure = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val pfd = try {
            Builder()
                .setSession("Safety First")
                .addAddress(VPN_ADDRESS, 24)
                .addDnsServer(DNS_ADDRESS)
                .addRoute(DNS_ADDRESS, 32)
                .addDisallowedApplication(packageName)
                .setBlocking(true)
                .setMetered(false)
                .setConfigureIntent(configure)
                .establish()
        } catch (e: Exception) {
            Log.e(TAG, "establish failed", e)
            null
        }
        if (pfd == null) {
            VpnState.setStatus(VpnState.Status.ERROR, "Android didn't allow the VPN. Is another VPN active?")
            ThreatNotifier.connectionUpdate(this, "Couldn't start protection")
            stopSelf()
            return
        }
        vpnInterface = pfd
        output = FileOutputStream(pfd.fileDescriptor)
        workers = Executors.newFixedThreadPool(8)
        reader = Thread({ readLoop(pfd) }, "dns-reader").apply { start() }
        VpnState.setStatus(VpnState.Status.ON)
        ThreatNotifier.connectionUpdate(this, "Protection is on")
    }

    private fun readLoop(pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val buf = ByteArray(32767)
        try {
            while (!Thread.currentThread().isInterrupted) {
                val n = input.read(buf)
                if (n <= 0) continue
                val query = DnsPacket.parse(buf, n) ?: continue
                workers?.execute { handle(query) }
            }
        } catch (e: Exception) {
            // Closing the interface during shutdown ends up here; that's expected.
            if (vpnInterface != null) Log.w(TAG, "read loop ended", e)
        }
    }

    private fun handle(query: DnsPacket.Query) {
        val verdict = ThreatEngine.evaluate(query.name)
        VpnState.addLookup(query.name, verdict)
        EventStore.get(this).record(verdict)
        when (verdict.action) {
            Action.BLOCK -> {
                write(DnsPacket.blockedResponse(query))
                ThreatNotifier.threat(this, query.name, verdict)
            }
            Action.WARN -> {
                forward(query)
                ThreatNotifier.threat(this, query.name, verdict)
            }
            Action.ALLOW -> forward(query)
        }
    }

    /** Sends the lookup to a real resolver and relays the answer back to the app. */
    private fun forward(query: DnsPacket.Query) {
        val payload = query.payload
        val servers = upstream.ifEmpty { FALLBACK_DNS.map(InetAddress::getByName) }
        val first = preferred.coerceIn(0, servers.size - 1)
        for (i in servers.indices) {
            val pick = (first + i) % servers.size
            val server = servers[pick]
            try {
                DatagramSocket().use { socket ->
                    protect(socket) // send this socket outside the VPN, or it would loop back to us
                    socket.soTimeout = 2500
                    socket.send(DatagramPacket(payload, payload.size, InetSocketAddress(server, 53)))
                    val resp = DatagramPacket(ByteArray(4096), 4096)
                    socket.receive(resp)
                    write(DnsPacket.wrapResponse(query, resp.data.copyOf(resp.length)))
                }
                preferred = pick
                return
            } catch (e: Exception) {
                Log.d(TAG, "DNS via $server failed: ${e.message}")
            }
        }
    }

    private fun write(packet: ByteArray) {
        synchronized(outputLock) {
            try {
                output?.write(packet)
            } catch (e: Exception) {
                Log.d(TAG, "write failed: ${e.message}")
            }
        }
    }

    private fun updateUpstream(lp: LinkProperties) {
        if (lp.interfaceName?.startsWith("tun") == true) return // that's us
        val servers = lp.dnsServers.filter { it.hostAddress != DNS_ADDRESS }
        // IPv4 first: some networks advertise IPv6 resolvers that don't actually answer.
        val ordered = servers.sortedBy { if (it is java.net.Inet4Address) 0 else 1 }
        if (ordered.isNotEmpty() && ordered != upstream) {
            upstream = ordered
            preferred = 0
        }
        // "Private DNS: hostname" sends lookups over encrypted DNS that bypasses our filter.
        VpnState.setPrivateDnsBypass(lp.isPrivateDnsActive && lp.privateDnsServerName != null)
    }

    private fun shutdown(): Unit = synchronized(lifecycleLock) {
        val pfd = vpnInterface ?: return
        vpnInterface = null
        try {
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
        }
        reader?.interrupt()
        workers?.shutdownNow()
        try { pfd.close() } catch (_: Exception) {}
        synchronized(outputLock) { output = null }
        EventStore.get(this).flushAllowed()
        VpnState.setStatus(VpnState.Status.OFF)
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onRevoke() {
        // Another VPN took over, or the user turned us off in system settings.
        AppPrefs.setVpnWanted(this, false)
        shutdown()
        ThreatNotifier.connectionUpdate(this, "Protection was turned off by Android")
        super.onRevoke()
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Protection status", NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) }
        )
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, SafetyFirstVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Safety First")
            .setContentText("Protection is on")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open)
            .addAction(0, "Turn off", stop)
            .build()
        startForeground(FOREGROUND_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
    }
}
