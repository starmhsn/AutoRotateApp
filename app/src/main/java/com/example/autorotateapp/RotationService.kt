package com.example.autorotateapp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.app.PendingIntent
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat

enum class RotationMode { OFF, AUTO, LOCK }

class RotationService : Service(), SensorEventListener {

    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastOrientation = -1

    @Volatile
    private var isForegroundRunning = false
    
    private val THRESHOLD = 7.0f
    private val HYSTERESIS = 2.0f
    
    private val ROTATION_PORTRAIT = 0
    private val ROTATION_LANDSCAPE = 1
    private val ROTATION_REVERSE_PORTRAIT = 2
    private val ROTATION_REVERSE_LANDSCAPE = 3

    companion object {
        const val CHANNEL_ID = "AutoRotateChannel"
        const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "com.example.autorotateapp.action.STOP"
        const val EXTRA_MODE = "mode"
        const val MODE_AUTO = "auto"
        const val MODE_LOCK = "lock"

        @Volatile
        var mode = RotationMode.OFF
            private set

        val isRunning: Boolean
            get() = mode != RotationMode.OFF
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        acquireWakeLock()
        setupSensors()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Auto-Rotate Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Monitors accelerometer for auto-rotate"
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AutoRotate::WakeLock")
        wakeLock?.acquire()
    }

    private fun setupSensors() {
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        
        if (accelerometer != null) {
            sensorManager?.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI)
            Log.d("AutoRotateService", "Accelerometer registered")
        } else {
            Log.e("AutoRotateService", "No accelerometer found")
        }
    }

    private fun startForegroundNotification() {
        // Action button: stop auto-rotate from the notification shade
        val stopIntent = Intent(this, RotationService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Tap notification body: open the app
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val openPending = PendingIntent.getActivity(
            this, 1, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val locked = mode == RotationMode.LOCK
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(if (locked) "Orientation LOCKED" else "Auto-Rotate Active")
            .setContentText(
                if (locked) "Screen frozen in current orientation"
                else "Monitoring device orientation"
            )
            .setSmallIcon(android.R.drawable.ic_menu_rotate)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "STOP Auto-Rotate",
                stopPending
            )
            .build()
        
        startForeground(NOTIFICATION_ID, notification)
        isForegroundRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val requestedMode = when (intent?.getStringExtra(EXTRA_MODE)) {
            MODE_LOCK -> RotationMode.LOCK
            else -> RotationMode.AUTO
        }

        // Stability: ignore redundant requests for the mode already active
        if (requestedMode == mode && isForegroundRunning) {
            return START_STICKY
        }

        mode = requestedMode

        if (mode == RotationMode.LOCK) {
            // Freeze the screen at its current orientation
            lockCurrentOrientation()
        } else {
            startForegroundNotification()
        }
        return START_STICKY
    }

    private fun lockCurrentOrientation() {
        try {
            // Read the rotation the screen is currently in and keep forcing it
            val current = Settings.System.getInt(
                contentResolver, Settings.System.USER_ROTATION, ROTATION_PORTRAIT
            )
            lastOrientation = current
            Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, current)
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
            Log.d("AutoRotateService", "Locked orientation to $current")
            startForegroundNotification()
        } catch (e: Exception) {
            Log.e("AutoRotateService", "Failed to lock orientation", e)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        event?.let { e ->
            if (e.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                detectOrientation(e.values)
            }
        }
    }

    private fun detectOrientation(values: FloatArray) {
        // In LOCK mode the orientation is frozen — ignore sensor input
        if (mode == RotationMode.LOCK) return

        val x = values[0]
        val y = values[1]
        val z = values[2]
        
        var newOrientation = -1
        
        when {
            y > THRESHOLD -> newOrientation = ROTATION_PORTRAIT           // Upright (y is positive when held upright)
            y < -THRESHOLD -> newOrientation = ROTATION_REVERSE_PORTRAIT  // Upside down
            x > THRESHOLD -> newOrientation = ROTATION_LANDSCAPE          // Top edge to the left
            x < -THRESHOLD -> newOrientation = ROTATION_REVERSE_LANDSCAPE // Top edge to the right
        }
        
        if (newOrientation != -1 && newOrientation != lastOrientation) {
            val shouldRotate = when (lastOrientation) {
                ROTATION_PORTRAIT -> y > (THRESHOLD - HYSTERESIS) || x > THRESHOLD || x < -THRESHOLD
                ROTATION_REVERSE_PORTRAIT -> y < -(THRESHOLD - HYSTERESIS) || x > THRESHOLD || x < -THRESHOLD
                ROTATION_LANDSCAPE -> x > (THRESHOLD - HYSTERESIS) || y > THRESHOLD || y < -THRESHOLD
                ROTATION_REVERSE_LANDSCAPE -> x < -(THRESHOLD - HYSTERESIS) || y > THRESHOLD || y < -THRESHOLD
                else -> true
            }
            
            if (shouldRotate) {
                lastOrientation = newOrientation
                setSystemRotation(newOrientation)
                Log.d("AutoRotateService", "Rotation changed to $newOrientation")
            }
        }
    }

    private fun setSystemRotation(rotation: Int) {
        try {
            Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, rotation)
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
        } catch (e: Exception) {
            Log.e("AutoRotateService", "Failed to set rotation", e)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        mode = RotationMode.OFF
        isForegroundRunning = false
        sensorManager?.unregisterListener(this)
        wakeLock?.release()
        stopForeground(true)
        Log.d("AutoRotateService", "Service destroyed")
    }
}