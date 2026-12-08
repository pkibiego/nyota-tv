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
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.ProtectionState
import com.nyota.tv.protection.api.ApiException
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
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                manager.disconnect()
                handler.postDelayed({ stopSelf() }, 1_000)
            }
            ACTION_SYNC -> executor.execute { manager.syncConfig() }
            ACTION_RECONNECT, ACTION_CONNECT, null -> {
                registerNetworkCallback()
                executor.execute { manager.connect() }
            }
        }
        scheduleHeartbeat()
        return START_STICKY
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
        if (snapshot.tunnel == ProtectionState.NOT_CONFIGURED) return
        getSystemService(NotificationManager::class.java).notify(
            NOTIFICATION_ID,
            buildNotification("${snapshot.tunnel.label} · DNS ${snapshot.dns.label}")
        )
    }

    private fun registerNetworkCallback() {
        if (callback != null) return
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                executor.execute {
                    val stored = SecureConfigStore(this@ProtectionService).load()
                    if (stored?.autoConnect == true) {
                        Thread.sleep(2_000)
                        manager.connect()
                    }
                }
            }
        }
        callback = networkCallback
        connectivity.registerDefaultNetworkCallback(networkCallback)
    }

    private fun scheduleHeartbeat() {
        handler.removeCallbacksAndMessages(null)
        val tick = object : Runnable {
            override fun run() {
                executor.execute {
                    val stored = SecureConfigStore(this@ProtectionService).load()
                        ?: return@execute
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
                handler.postDelayed(this, 60_000)
            }
        }
        handler.post(tick)
    }

    override fun onDestroy() {
        manager.removeListener(stateListener)
        callback?.let { runCatching { connectivity.unregisterNetworkCallback(it) } }
        callback = null
        handler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_CONNECT = "com.nyota.tv.protection.CONNECT"
        const val ACTION_DISCONNECT = "com.nyota.tv.protection.DISCONNECT"
        const val ACTION_RECONNECT = "com.nyota.tv.protection.RECONNECT"
        const val ACTION_SYNC = "com.nyota.tv.protection.SYNC"
        private const val CHANNEL = "nyota_protection"
        private const val NOTIFICATION_ID = 4101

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
