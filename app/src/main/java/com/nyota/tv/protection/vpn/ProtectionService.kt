package com.nyota.tv.protection.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.nyota.tv.MainActivity
import com.nyota.tv.NyotaApplication
import com.nyota.tv.R
import com.nyota.tv.protection.ProtectionMode
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.ProtectionState
import com.nyota.tv.protection.api.ApiException
import com.nyota.tv.protection.config.ProtectionModeStore
import com.nyota.tv.protection.config.SecureConfigStore
import java.util.concurrent.Executors

class ProtectionService : Service() {
    private val manager by lazy { (application as NyotaApplication).protectionManager }
    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var connectivity: ConnectivityManager
    private var callback: ConnectivityManager.NetworkCallback? = null
    private val stateListener: (ProtectionSnapshot) -> Unit = { snapshot ->
        handler.post {
            updateNotification(snapshot)
            if (snapshot.tunnel == ProtectionState.REVOKED) stopSelf()
        }
    }

    override fun onCreate() {
        super.onCreate()
        connectivity = getSystemService(ConnectivityManager::class.java)
        manager.addListener(stateListener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        val action = intent?.action
        when (action) {
            ACTION_DISCONNECT -> {
                // Disconnect tears the tunnel down and then stops; it must not arm the
                // heartbeat, because the heartbeat's handler traffic used to cancel this
                // stopSelf() and leave the service, its notification and a 60 s poll alive.
                manager.disconnect()
                handler.removeCallbacks(heartbeat)
                handler.postDelayed({ stopSelf() }, 1_000)
                return START_NOT_STICKY
            }
            ACTION_SYNC -> executor.execute { manager.syncConfig() }
            ACTION_RECONNECT, ACTION_CONNECT, null -> {
                registerNetworkCallback()
                executor.execute { manager.connect() }
            }
        }
        scheduleHeartbeat()
        return if (ServiceActions.requestsStickyRestart(action)) START_STICKY else START_NOT_STICKY
    }

    private fun startForegroundCompat() {
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                "Nyota protection",
                NotificationManager.IMPORTANCE_LOW
            )
        )
        val notification = buildNotification("DNS filtering is starting")
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, ProtectionService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Nyota protection")
            .setContentText(text)
            .setContentIntent(open)
            .addAction(0, "Disconnect", stop)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(snapshot: ProtectionSnapshot) {
        if (snapshot.mode == ProtectionMode.NYOTA_PRIVATE &&
            snapshot.tunnel == ProtectionState.NOT_CONFIGURED
        ) {
            return
        }
        val text = when {
            snapshot.mode == ProtectionMode.PUBLIC_ADGUARD &&
                snapshot.tunnel == ProtectionState.CONNECTED -> "AdGuard DNS · Connected"
            snapshot.mode == ProtectionMode.PUBLIC_ADGUARD ->
                "DNS is not filtered — protection is off"
            snapshot.tunnel == ProtectionState.CONNECTED ->
                "${snapshot.tunnel.label} · DNS ${snapshot.dns.label}"
            // Be explicit: a down tunnel means lookups leave the TV unfiltered.
            else -> "Tunnel down — DNS is not filtered"
        }
        getSystemService(NotificationManager::class.java).notify(
            NOTIFICATION_ID,
            buildNotification(text)
        )
    }

    private fun registerNetworkCallback() {
        if (callback != null) return
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                executor.execute {
                    val mode = manager.snapshot().mode
                    val armed = when (mode) {
                        ProtectionMode.PUBLIC_ADGUARD ->
                            ProtectionModeStore(this@ProtectionService).publicAutoConnect()
                        ProtectionMode.NYOTA_PRIVATE ->
                            SecureConfigStore(this@ProtectionService).load()?.autoConnect == true
                    }
                    if (armed) {
                        Thread.sleep(2_000)
                        manager.connect()
                    }
                }
            }
        }
        callback = networkCallback
        connectivity.registerDefaultNetworkCallback(networkCallback)
    }

    private val heartbeat = object : Runnable {
        override fun run() {
            executor.execute {
                if (manager.snapshot().mode == ProtectionMode.NYOTA_PRIVATE) {
                    val stored = SecureConfigStore(this@ProtectionService).load()
                    if (stored != null) {
                        val current = manager.snapshot()
                        runCatching {
                            val version = manager.api.sendHeartbeat(
                                stored.apiToken,
                                current.tunnel.name,
                                current.dns.name
                            )
                            manager.noteBackendSuccess()
                            if (version != stored.config.configVersion) {
                                manager.syncConfig()
                            }
                        }.onFailure { error ->
                            if (error is ApiException.Unauthorized) {
                                manager.syncConfig()
                            } else {
                                manager.noteBackendFailure()
                            }
                        }
                        manager.recheckDns()
                    }
                }
            }
            handler.postDelayed(this, HEARTBEAT_INTERVAL_MS)
        }
    }

    /**
     * Cancels and re-arms only the heartbeat. It previously called
     * removeCallbacksAndMessages(null), which also swallowed the disconnect path's pending
     * stopSelf() and any other work posted to this handler.
     */
    private fun scheduleHeartbeat() {
        handler.removeCallbacks(heartbeat)
        handler.post(heartbeat)
    }

    override fun onDestroy() {
        manager.removeListener(stateListener)
        callback?.let { runCatching { connectivity.unregisterNetworkCallback(it) } }
        callback = null
        handler.removeCallbacks(heartbeat)
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        val ACTION_CONNECT = ServiceActions.CONNECT
        val ACTION_DISCONNECT = ServiceActions.DISCONNECT
        val ACTION_RECONNECT = ServiceActions.RECONNECT
        val ACTION_SYNC = ServiceActions.SYNC
        private const val CHANNEL = "nyota_protection"
        private const val NOTIFICATION_ID = 4101
        private const val HEARTBEAT_INTERVAL_MS = 60_000L

        fun start(context: Context) {
            val intent = Intent(context, ProtectionService::class.java)
                .setAction(ACTION_CONNECT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, ProtectionService::class.java)
                    .setAction(ACTION_DISCONNECT)
            )
        }
    }
}
