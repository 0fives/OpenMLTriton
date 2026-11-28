package au.openmltriton.drive

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import au.openmltriton.App
import au.openmltriton.MainActivity
import au.openmltriton.R

/** Keeps recording while other apps (music, navigation) are on screen. */
class TrackingService : Service() {
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as App
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                getSystemService(NotificationManager::class.java)
                    .createNotificationChannel(NotificationChannel("drive", "Trip recording", NotificationManager.IMPORTANCE_LOW))
            }
            val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
                if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
            val notification: Notification = NotificationCompat.Builder(this, "drive")
                .setSmallIcon(R.drawable.ic_notification).setContentTitle("OpenMLTriton")
                .setContentText("Recording trips").setContentIntent(open).setOngoing(true).build()
            val located = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (Build.VERSION.SDK_INT < 29) ServiceCompat.startForeground(this, 1, notification, 0)
            else try {
                if (!located) throw SecurityException("no location permission yet")
                ServiceCompat.startForeground(this, 1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } catch (e: SecurityException) {
                // Newer Android refuses a location service started at boot unless location is allowed "all the time".
                // Keep the adapter running; opening the app upgrades the service.
                ServiceCompat.startForeground(this, 1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            }
            if (wake == null) {
                wake = (getSystemService(Context.POWER_SERVICE) as PowerManager)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "openmltriton:drive").apply { acquire(24 * 60 * 60 * 1000L) }
            }
            app.engine.start()
        } catch (e: Exception) { // some Android versions refuse background starts
            android.util.Log.w("OpenMLTriton", "could not start recording", e)
            stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        (application as App).engine.stop()
        wake?.let { if (it.isHeld) it.release() }
        wake = null
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, TrackingService::class.java))
            } catch (e: Exception) {
                android.util.Log.w("OpenMLTriton", "could not start service", e)
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if ((context.applicationContext as App).store.autoStart) TrackingService.start(context)
    }
}
