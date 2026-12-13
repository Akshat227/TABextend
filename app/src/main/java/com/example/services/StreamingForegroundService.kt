package com.example.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

/**
 * Keeps the Android display receiver session active while streaming.
 * Includes explicit API 24 compatibility (NotificationChannel and
 * startForegroundService are gated on API 26+, foregroundServiceType on API 29+/34+).
 */
class StreamingForegroundService : Service() {

  private var wifiLock: WifiManager.WifiLock? = null

  override fun onCreate() {
    super.onCreate()
    ensureChannel()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        sendBroadcast(Intent(BROADCAST_DISCONNECT_REQUESTED).setPackage(packageName))
        releaseLocks()
        stopSelfSafe()
        return START_NOT_STICKY
      }
      else -> {
        val statusText = intent?.getStringExtra(EXTRA_STATUS_TEXT) ?: getString(R.string.display_only_badge)
        val notification = buildNotification(statusText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          startForeground(
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
          )
        } else {
          startForeground(NOTIFICATION_ID, notification)
        }
        acquireWifiLock()
      }
    }
    return START_STICKY
  }

  override fun onDestroy() {
    releaseLocks()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun acquireWifiLock() {
    if (wifiLock?.isHeld == true) return
    val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
    @Suppress("DEPRECATION")
    val mode =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
      } else {
        WifiManager.WIFI_MODE_FULL_HIGH_PERF
      }
    wifiLock =
      wm.createWifiLock(mode, "TabExtend:StreamWifiLock").apply {
        setReferenceCounted(false)
        try {
          acquire()
        } catch (_: SecurityException) {
        }
      }
  }

  private fun releaseLocks() {
    try {
      if (wifiLock?.isHeld == true) wifiLock?.release()
    } catch (_: Throwable) {
    }
    wifiLock = null
  }

  private fun stopSelfSafe() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      stopForeground(STOP_FOREGROUND_REMOVE)
    } else {
      @Suppress("DEPRECATION")
      stopForeground(true)
    }
    stopSelf()
  }

  private fun ensureChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.notification_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = getString(R.string.notification_channel_desc)
          setShowBadge(false)
        }
      mgr.createNotificationChannel(channel)
    }
  }

  private fun buildNotification(statusText: String): Notification {
    val openAppIntent =
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val pendingFlags =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
      } else {
        PendingIntent.FLAG_UPDATE_CURRENT
      }
    val openPending = PendingIntent.getActivity(this, 0, openAppIntent, pendingFlags)

    val stopIntent = Intent(this, StreamingForegroundService::class.java).setAction(ACTION_STOP)
    val stopPending = PendingIntent.getService(this, 1, stopIntent, pendingFlags)

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher_round)
      .setContentTitle(getString(R.string.notification_title_active))
      .setContentText(statusText)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setContentIntent(openPending)
      .addAction(0, getString(R.string.notification_action_disconnect), stopPending)
      .build()
  }

  companion object {
    const val CHANNEL_ID = "tabextend_display_session"
    const val NOTIFICATION_ID = 4102
    const val ACTION_START = "com.example.action.START_STREAM_SERVICE"
    const val ACTION_STOP = "com.example.action.STOP_STREAM_SERVICE"
    const val EXTRA_STATUS_TEXT = "extra_status_text"
    const val BROADCAST_DISCONNECT_REQUESTED = "com.example.broadcast.DISCONNECT_REQUESTED"

    fun start(context: Context, statusText: String) {
      val intent =
        Intent(context, StreamingForegroundService::class.java)
          .setAction(ACTION_START)
          .putExtra(EXTRA_STATUS_TEXT, statusText)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun stop(context: Context) {
      val intent = Intent(context, StreamingForegroundService::class.java).setAction(ACTION_STOP)
      try {
        context.stopService(intent)
      } catch (_: Throwable) {
      }
    }
  }
}
