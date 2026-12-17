package com.example.autorotateapp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.autorotateapp.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity(), SensorEventListener {

    private lateinit var binding: ActivityMainBinding
    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var isServiceRunning = false
    private var currentRotation = 0
    private var lastOrientation = -1
    
    // Thresholds for orientation detection (in m/s²)
    private val THRESHOLD = 7.0f
    private val HYSTERESIS = 2.0f
    
    // Rotation constants
    private val ROTATION_PORTRAIT = 0
    private val ROTATION_LANDSCAPE = 1
    private val ROTATION_REVERSE_PORTRAIT = 2
    private val ROTATION_REVERSE_LANDSCAPE = 3

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        
        setupUI()
        checkPermissions()
        updateStatusDisplay()
    }

    private fun setupUI() {
        binding.btnToggle.setOnClickListener {
            // Two options only: AUTO-ROTATE <-> LOCK
            // From OFF the first click starts AUTO-ROTATE
            val nextMode = when (RotationService.mode) {
                RotationMode.AUTO -> RotationService.MODE_LOCK
                else -> RotationService.MODE_AUTO
            }
            if (nextMode == RotationService.MODE_AUTO &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                !Settings.System.canWrite(this)) {
                Toast.makeText(this, "WRITE_SETTINGS permission required!", Toast.LENGTH_LONG).show()
                openWriteSettingsPermission()
                return@setOnClickListener
            }

            isServiceRunning = true
            val intent = Intent(this, RotationService::class.java).apply {
                putExtra(RotationService.EXTRA_MODE, nextMode)
            }
            startForegroundService(intent)

            // Refresh UI after the service has processed the mode change
            binding.root.postDelayed({ updateUI() }, 400)
            updateUI()
            Toast.makeText(
                this,
                if (nextMode == RotationService.MODE_LOCK) "Orientation locked"
                else "Auto-rotate enabled",
                Toast.LENGTH_SHORT
            ).show()
        }
        
        binding.btnTestRotation.setOnClickListener {
            testRotation()
        }
        
        binding.btnOpenSettings.setOnClickListener {
            openWriteSettingsPermission()
        }
        
        binding.btnCalibrate.setOnClickListener {
            calibrateSensor()
        }
    }

    private fun checkPermissions() {
        // Check BODY_SENSORS permission
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.BODY_SENSORS) 
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, 
                arrayOf(Manifest.permission.BODY_SENSORS), 100)
        }
        
        // Check POST_NOTIFICATIONS permission (Android 13+) so the service
        // notification with the stop toggle is visible
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        }
        
        // Check WRITE_SETTINGS permission (special permission)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!Settings.System.canWrite(this)) {
                binding.btnOpenSettings.visibility = Button.VISIBLE
                binding.tvPermissionStatus.text = "❌ WRITE_SETTINGS permission NOT granted"
                binding.tvPermissionStatus.setTextColor(0xFFFF0000.toInt())
            } else {
                binding.btnOpenSettings.visibility = Button.GONE
                binding.tvPermissionStatus.text = "✅ WRITE_SETTINGS permission granted"
                binding.tvPermissionStatus.setTextColor(0xFF00FF00.toInt())
            }
        }
        
        // Check battery optimization
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                binding.tvBatteryStatus.text = "⚠️ Battery optimization ON (may stop service)"
                binding.tvBatteryStatus.setTextColor(0xFFFFA500.toInt())
            } else {
                binding.tvBatteryStatus.text = "✅ Battery optimization OFF"
                binding.tvBatteryStatus.setTextColor(0xFF00FF00.toInt())
            }
        }
    }

    private fun openWriteSettingsPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)
            intent.data = Uri.parse("package:$packageName")
            startActivityForResult(intent, 200)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 200) {
            checkPermissions()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100) {
            checkPermissions()
        }
    }

    private fun testRotation() {
        // Cycle through rotations for testing
        currentRotation = (currentRotation + 1) % 4
        setSystemRotation(currentRotation)
        updateStatusDisplay()
        Toast.makeText(this, "Set rotation to $currentRotation", Toast.LENGTH_SHORT).show()
    }

    private fun calibrateSensor() {
        // Reset orientation detection
        lastOrientation = -1
        Toast.makeText(this, "Calibration reset - rotate device to test", Toast.LENGTH_SHORT).show()
    }

    private fun setSystemRotation(rotation: Int) {
        try {
            Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, rotation)
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
            Log.d("AutoRotate", "Set rotation to $rotation")
        } catch (e: Exception) {
            Log.e("AutoRotate", "Failed to set rotation", e)
            Toast.makeText(this, "Failed: ${e.message}", Toast.LENGTH_LONG).show()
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
        if (RotationService.mode == RotationMode.LOCK) return

        val x = values[0]
        val y = values[1]
        val z = values[2]
        
        // Determine orientation based on gravity vector
        var newOrientation = -1
        
        when {
            y > THRESHOLD -> newOrientation = ROTATION_PORTRAIT           // Upright (y is positive when held upright)
            y < -THRESHOLD -> newOrientation = ROTATION_REVERSE_PORTRAIT  // Upside down
            x > THRESHOLD -> newOrientation = ROTATION_LANDSCAPE          // Top edge to the left
            x < -THRESHOLD -> newOrientation = ROTATION_REVERSE_LANDSCAPE // Top edge to the right
        }
        
        // Apply hysteresis to prevent jitter
        if (newOrientation != -1 && newOrientation != lastOrientation) {
            // Check if we've crossed the hysteresis threshold
            val shouldRotate = when (lastOrientation) {
                ROTATION_PORTRAIT -> y > (THRESHOLD - HYSTERESIS) || x > THRESHOLD || x < -THRESHOLD
                ROTATION_REVERSE_PORTRAIT -> y < -(THRESHOLD - HYSTERESIS) || x > THRESHOLD || x < -THRESHOLD
                ROTATION_LANDSCAPE -> x > (THRESHOLD - HYSTERESIS) || y > THRESHOLD || y < -THRESHOLD
                ROTATION_REVERSE_LANDSCAPE -> x < -(THRESHOLD - HYSTERESIS) || y > THRESHOLD || y < -THRESHOLD
                else -> true
            }
            
            if (shouldRotate) {
                lastOrientation = newOrientation
                currentRotation = newOrientation
                setSystemRotation(newOrientation)
                runOnUiThread { updateStatusDisplay() }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // Not used
    }

    private fun updateUI() {
        when (RotationService.mode) {
            RotationMode.AUTO -> {
                binding.btnToggle.text = "STOP Auto-Rotate"
                binding.btnToggle.setBackgroundColor(0xFFFF0000.toInt())
                binding.tvServiceStatus.text = "🟢 Auto-Rotate RUNNING"
                binding.tvServiceStatus.setTextColor(0xFF00FF00.toInt())
            }
            RotationMode.LOCK -> {
                binding.btnToggle.text = "UNLOCK Orientation"
                binding.btnToggle.setBackgroundColor(0xFFFFA500.toInt())
                binding.tvServiceStatus.text = "🔒 Orientation LOCKED"
                binding.tvServiceStatus.setTextColor(0xFFFFA500.toInt())
            }
            RotationMode.OFF -> {
                binding.btnToggle.text = "START Auto-Rotate"
                binding.btnToggle.setBackgroundColor(0xFF00FF00.toInt())
                binding.tvServiceStatus.text = "🔴 Service STOPPED"
                binding.tvServiceStatus.setTextColor(0xFFFF0000.toInt())
            }
        }
    }

    private fun updateStatusDisplay() {
        val rotationNames = arrayOf("Portrait (0°)", "Landscape (90°)", "Reverse Portrait (180°)", "Reverse Landscape (270°)")
        binding.tvCurrentRotation.text = "Current: ${rotationNames[currentRotation]}"
        
        // Get actual system rotation
        val systemRotation = Settings.System.getInt(contentResolver, Settings.System.USER_ROTATION, -1)
        binding.tvSystemRotation.text = "System: ${if (systemRotation >= 0) rotationNames[systemRotation] else "Unknown"}"
        
        // Show accelerometer values
        binding.tvAccelValues.text = "Waiting for sensor data..."
    }

    override fun onResume() {
        super.onResume()
        // Sync state in case the service was toggled from the Quick Settings tile
        isServiceRunning = RotationService.isRunning
        updateUI()
        if (isServiceRunning && accelerometer != null) {
            sensorManager?.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI)
        }
        updateStatusDisplay()
    }

    override fun onPause() {
        super.onPause()
        // Keep sensor registered for foreground service
        // sensorManager?.unregisterListener(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        sensorManager?.unregisterListener(this)
    }
}