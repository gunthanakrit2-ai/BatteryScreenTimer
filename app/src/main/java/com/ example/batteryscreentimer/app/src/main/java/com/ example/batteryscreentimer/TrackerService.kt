package com.example.batteryscreentimer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TrackerService : Service() {

    private var wasFullCharged = false

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val prefs = getSharedPreferences("ScreenTrackerPrefs", Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()

            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> {
                    prefs.edit()
                        .putBoolean("is_screen_on", true)
                        .putLong("screen_on_start", now)
                        .apply()
                }
                Intent.ACTION_SCREEN_OFF -> {
                    val start = prefs.getLong("screen_on_start", now)
                    val accumulated = prefs.getLong("accumulated_ms", 0L)
                    val session = if (start > 0) (now - start) else 0L
                    prefs.edit()
                        .putBoolean("is_screen_on", false)
                        .putLong("accumulated_ms", accumulated + session)
                        .putLong("screen_on_start", 0L)
                        .apply()
                    updateNotification()
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1

                    val isChargingOrFull = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                                           status == BatteryManager.BATTERY_STATUS_FULL

                    if (pct == 100 && isChargingOrFull) {
                        if (!wasFullCharged) {
                            wasFullCharged = true
                            val timeStr = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date())
                            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                            val screenCurrentlyOn = pm.isInteractive

                            prefs.edit()
                                .putLong("accumulated_ms", 0L)
                                .putLong("screen_on_start", if (screenCurrentlyOn) now else 0L)
                                .putBoolean("is_screen_on", screenCurrentlyOn)
                                .putInt("start_battery_pct", 100)
                                .putString("last_reset_time", "$timeStr (ชาร์จเต็ม 100%)")
                                .apply()
                            updateNotification()
                        }
                    } else if (pct in 1..98) {
                        wasFullCharged = false
                    }
                    updateNotification()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(1, buildNotification("กำลังเริ่มติดตามการใช้งาน..."))

        val prefs = getSharedPreferences("ScreenTrackerPrefs", Context.MODE_PRIVATE)
        if (!prefs.contains("start_battery_pct")) {
            val batteryStatus = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) ?: 100
            val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val pct = (level * 100) / scale
            val timeStr = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date())

            prefs.edit()
                .putBoolean("is_screen_on", true)
                .putLong("screen_on_start", System.currentTimeMillis())
                .putInt("start_battery_pct", pct)
                .putString("last_reset_time", timeStr)
                .apply()
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        registerReceiver(systemReceiver, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(systemReceiver)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            "ScreenTrackerChannel",
            "สถานะการจับเวลาหน้าจอ",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent, PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, "ScreenTrackerChannel")
            .setContentTitle("จับเวลาหน้าจอ & แบตเตอรี่")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_recent_history)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification() {
        val prefs = getSharedPreferences("ScreenTrackerPrefs", Context.MODE_PRIVATE)
        val accumulatedMs = prefs.getLong("accumulated_ms", 0L)
        val screenOnStart = prefs.getLong("screen_on_start", 0L)
        val isScreenOn = prefs.getBoolean("is_screen_on", false)

        val currentSession = if (isScreenOn && screenOnStart > 0) (System.currentTimeMillis() - screenOnStart) else 0L
        val totalMinutes = (accumulatedMs + currentSession) / 60000
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60

        val batteryStatus = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val currentPct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val startPct = prefs.getInt("start_battery_pct", currentPct)
        val usedPct = (startPct - currentPct).coerceAtLeast(0)

        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(1, buildNotification("เปิดจอ: ${hours} ชม. ${mins} นาที | ใช้แบตไป ${usedPct}%"))
    }
}
