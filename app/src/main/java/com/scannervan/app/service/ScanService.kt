package com.scannervan.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.scannervan.app.MainActivity
import com.scannervan.app.R
import com.scannervan.app.domain.ScanCoordinator
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Optional foreground service that keeps the process alive while scanning with the screen off.
 * It holds no scanning logic of its own: the singleton ScanCoordinator does the scanning.
 * It is only started when the user enables background scanning in Settings.
 */
@AndroidEntryPoint
class ScanService : Service() {
    @Inject lateinit var coordinator: ScanCoordinator

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            coordinator.stop(userInitiated = true)
            stopSelf()
            return START_NOT_STICKY
        }
        val notification = buildNotification()
        var started = false
        try {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
            started = true
        } catch (_: Exception) {
            // Location type needs the location permission; fall back to the device type only.
        }
        if (!started) {
            try {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
                started = true
            } catch (_: Exception) {
            }
        }
        if (!started) stopSelf()
        return START_NOT_STICKY
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Background scanning", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ScanService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_scan)
            .setContentTitle("SCANNER VAN is scanning")
            .setContentText("Looking for Bluetooth LE and Wi-Fi signals. Nothing leaves this device.")
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "scan"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.scannervan.app.STOP"

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, ScanService::class.java))
            } catch (_: Exception) {
                // Not allowed from the background, or permission missing: scanning continues while visible.
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, ScanService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}
