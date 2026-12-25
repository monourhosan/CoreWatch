package com.corewatch.companion.ble

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.corewatch.companion.CoreWatchApp
import com.corewatch.companion.MainActivity
import com.corewatch.companion.R

/**
 * Keeps the app running while it is linked to the watch or waiting for it. Without it, some phones (Oppo / Realme /
 * OnePlus "Hans" power manager, and similar on other brands) freeze the app the moment the screen turns off, which
 * stops syncing and cuts watch-face uploads short. The Bluetooth work itself stays in [WatchBleClient]; this service
 * only holds a notification, and a wake lock while the watch is linked or being searched for (the regular sync runs on a
 * timer that stands still while the phone sleeps). While it only waits for the watch, the phone may sleep.
 */
class WatchLinkService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val shown = runCatching {
            startForeground(NOTIFICATION_ID, notification(text), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        }.onFailure { Log.w(TAG, "Couldn't start the link service: ${it.message}") }.isSuccess
        if (!shown || !wanted) {
            stopSelf()
            return START_NOT_STICKY
        }
        running = this
        apply()
        // After a phone restart, an app update, or when Android had to stop the app: pick the link up again.
        (application as CoreWatchApp).hub.resumeLink()
        return START_STICKY
    }

    override fun onDestroy() {
        if (running === this) running = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    private fun apply() {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(text))
        if (busy && wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CoreWatch:link")
                .apply { setReferenceCounted(false); acquire() }
        } else if (!busy) {
            wakeLock?.let { if (it.isHeld) it.release() }
            wakeLock = null
        }
    }

    private fun notification(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Watch connection", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("Core Health")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    /** Starts the service after the phone restarts or the app is updated, so the link comes back without opening the app. */
    class Restart : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
            Log.i(TAG, "Starting after ${intent.action?.substringAfterLast('.')}")
            (context.applicationContext as CoreWatchApp).hub.resumeLink()
        }
    }

    companion object {
        private const val TAG = "CoreWatchBle"
        private const val CHANNEL = "watch_link"
        private const val NOTIFICATION_ID = 1

        // What the service should show and do. All of this is used on the main thread only.
        private var running: WatchLinkService? = null
        private var wanted = true
        private var text = "Looking for your watch"
        private var busy = false

        /** Runs the service with this [message]. [busy] = keep the phone's processor awake. */
        fun show(context: Context, message: String, busy: Boolean) {
            if (running != null && wanted && message == text && busy == this.busy) return
            wanted = true
            text = message
            this.busy = busy
            // Updating the running service directly also works from the background, where starting one may not.
            running?.apply() ?: runCatching {
                context.startForegroundService(Intent(context, WatchLinkService::class.java))
            }.onFailure { Log.w(TAG, "Couldn't start the link service: ${it.message}") }
        }

        fun stop() {
            // One that is still starting sees `wanted` and stops itself (Android insists that it shows up first).
            wanted = false
            running?.stopSelf()
            running = null
        }
    }
}
