package com.example.batteryscreentimer

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var tvScreenTime: TextView
    private lateinit var tvBatteryUsed: TextView
    private lateinit var tvLastReset: TextView
    private val handler = Handler(Looper.getMainLooper())

    private val updateRunnable = object : Runnable {
        override fun run() {
            updateUI()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvScreenTime = findViewById(R.id.tvScreenTime)
        tvBatteryUsed = findViewById(R.id.tvBatteryUsed)
        tvLastReset = findViewById(R.id.tvLastReset)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        val serviceIntent = Intent(this, TrackerService::class.java)
        ContextCompat.startForegroundService(this, serviceIntent)

        findViewById<Button>(R.id.btnReset).setOnClickListener {
            val prefs = getSharedPreferences("ScreenTrackerPrefs", Context.MODE_PRIVATE)
            val currentPct = getCurrentBatteryPercentage()
            val now = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
            prefs.edit()
                .putLong("accumulated_ms", 0L)
                .putLong("screen_on_start", System.currentTimeMillis())
                .putInt("start_battery_pct", currentPct)
                .putString("last_reset_time", now)
                .apply()
            updateUI()
            Toast.makeText(this, "รีเซ็ตตัวนับเริ่มต้นที่แบต $currentPct% แล้ว", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnBatteryOpt).setOnClickListener {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            } else {
                Toast.makeText(this, "อนุญาตการทำงานเบื้องหลังเรียบร้อยแล้ว", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(updateRunnable)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(updateRunnable)
    }

    private fun getCurrentBatteryPercentage(): Int {
        val batteryStatus = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) (level * 100) / scale else 100
    }

    private fun updateUI() {
        val prefs = getSharedPreferences("ScreenTrackerPrefs", Context.MODE_PRIVATE)
        val accumulatedMs = prefs.getLong("accumulated_ms", 0L)
        val screenOnStart = prefs.getLong("screen_on_start", System.currentTimeMillis())
        val isScreenOn = prefs.getBoolean("is_screen_on", true)

        val currentSession = if (isScreenOn && screenOnStart > 0) (System.currentTimeMillis() - screenOnStart) else 0L
        val totalSeconds = (accumulatedMs + currentSession) / 1000

        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        tvScreenTime.text = "$hours ชั่วโมง $minutes นาที $seconds วินาที"

        val currentPct = getCurrentBatteryPercentage()
        val startPct = prefs.getInt("start_battery_pct", currentPct)
        val usedPct = (startPct - currentPct).coerceAtLeast(0)
        tvBatteryUsed.text = "ใช้ไป $usedPct% (คงเหลือ $currentPct%)"

        val lastReset = prefs.getString("last_reset_time", "เริ่มนับตั้งแต่เปิดแอปครั้งแรก")
        tvLastReset.text = "เริ่มนับรอบล่าสุด: $lastReset (เริ่มที่ $startPct%)"
    }
}
