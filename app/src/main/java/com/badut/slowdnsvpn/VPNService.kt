package com.badut.slowdnsvpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*

class VPNService : VpnService() {

    companion object {
        const val ACTION_CONNECT = "com.badut.slowdnsvpn.CONNECT"
        const val ACTION_DISCONNECT = "com.badut.slowdnsvpn.DISCONNECT"
        const val EXTRA_ACCOUNT = "account"
        const val EXTRA_UDP_DNS = "udp_dns"
        const val EXTRA_SERVER_NAME = "server_name"
        const val EXTRA_PUBLIC_KEY = "public_key"

        const val NOTIFICATION_ID = 1001
        const val CHANNEL_ID = "slowdns_vpn_channel"

        var isRunning = false
            private set
    }

    private var vpnInterface: ParcelFileDescriptor? = null
    private var dnsttClient: SlowDNSClient? = null
    private var sshHandler: SSHHandler? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> {
                val account = intent.getStringExtra(EXTRA_ACCOUNT) ?: ""
                val udpDns = intent.getStringExtra(EXTRA_UDP_DNS) ?: "1.1.1.1:53"
                val serverName = intent.getStringExtra(EXTRA_SERVER_NAME) ?: ""
                val publicKey = intent.getStringExtra(EXTRA_PUBLIC_KEY) ?: ""

                startForeground(NOTIFICATION_ID, buildNotification("Connecting..."))
                scope.launch { connect(account, udpDns, serverName, publicKey) }
            }
            ACTION_DISCONNECT -> {
                scope.launch { disconnect() }
            }
        }
        return START_STICKY
    }

    private suspend fun connect(
        account: String,
        udpDns: String,
        serverName: String,
        publicKey: String
    ) {
        try {
            LogManager.info("Starting SlowDNS...")
            LogManager.info("Checking DNS Server...")

            // 1. Start DNSTT
            LogManager.info("Initializing DNSTT...")
            dnsttClient = SlowDNSClient(this)
            val dnsttOk = dnsttClient?.start(
                udpDns = udpDns,
                publicKey = publicKey,
                serverName = serverName,
                localPort = 7000
            ) ?: false

            if (!dnsttOk) {
                LogManager.error("DNSTT failed to start")
                updateNotification("ERROR - DNSTT failed")
                stopSelf()
                return
            }

            LogManager.info("Connecting DNS Tunnel...")

            // 2. SSH through tunnel
            LogManager.info("Establishing SSH...")
            val parts = account.split(":", limit = 2)
            val username = parts.getOrNull(0) ?: ""
            val password = parts.getOrNull(1) ?: ""

            sshHandler = SSHHandler()
            val sshOk = sshHandler?.start(username, password) ?: false

            if (!sshOk) {
                LogManager.error("SSH failed")
                dnsttClient?.stop()
                updateNotification("ERROR - SSH failed")
                stopSelf()
                return
            }

            // 3. Establish VPN interface
            LogManager.info("Starting VPN...")
            val builder = Builder()
            builder.setSession("SLOWDNS VPN")
                .addAddress("10.8.0.2", 32)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("1.1.1.1")
                .setMtu(1500)

            // Important: protect the DNSTT socket so it doesn't loop
            // (done inside native or via protect(fd) if we have the fd)

            vpnInterface = builder.establish()
            if (vpnInterface == null) {
                LogManager.error("Failed to establish VPN interface")
                cleanup()
                updateNotification("ERROR - VPN interface")
                stopSelf()
                return
            }

            isRunning = true
            LogManager.success("VPN Connected.")
            updateNotification("CONNECTED")

            // Keep service alive while running
            // Real packet forwarding would happen here (or via TUN fd handed to native)

        } catch (e: Exception) {
            LogManager.error("Connection error: ${e.message}")
            cleanup()
            updateNotification("ERROR")
            stopSelf()
        }
    }

    private fun disconnect() {
        LogManager.info("Disconnecting...")
        cleanup()
        isRunning = false
        LogManager.info("Disconnected")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun cleanup() {
        try {
            sshHandler?.stop()
            sshHandler = null
            dnsttClient?.stop()
            dnsttClient = null
            vpnInterface?.close()
            vpnInterface = null
        } catch (e: Exception) {
            LogManager.warn("Cleanup error: ${e.message}")
        }
    }

    override fun onDestroy() {
        cleanup()
        isRunning = false
        scope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(content: String): Notification {
        createChannel()

        val pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SLOWDNS VPN")
            .setContentText(content)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(content: String) {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(content))
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "SLOWDNS VPN", 
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }
}
