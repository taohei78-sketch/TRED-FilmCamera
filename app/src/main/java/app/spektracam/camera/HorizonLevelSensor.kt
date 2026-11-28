// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

data class HorizonLevelState(
    val rollDegrees: Float = 0f,     // Smooth tilt away from exact horizontal (-45..+45)
    val isLevel: Boolean = false,    // True within +/- 0.85 deg
    val isActive: Boolean = false    // False when phone is held flat face-up/face-down (>68 deg pitch)
)

/**
 * Ultra-low-power Leica/Ricoh-style Electronic Horizon Level Sensor (v2.8.0).
 * Uses TYPE_GRAVITY (with TYPE_ACCELEROMETER fallback) at SENSOR_DELAY_UI and automatically
 * unregisters whenever disabled or when the app pauses (zero idle battery drain).
 */
class HorizonLevelSensor(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val _state = MutableStateFlow(HorizonLevelState())
    val state: StateFlow<HorizonLevelState> = _state.asStateFlow()

    @Volatile private var displayRotation: Int = Surface.ROTATION_0
    @Volatile private var registered: Boolean = false
    private var smoothRoll: Float = 0f
    private var hasSeed: Boolean = false

    fun setDisplayRotation(rotation: Int) {
        displayRotation = rotation
    }

    fun start() {
        val sm = sensorManager ?: return
        val s = sensor ?: return
        if (registered) return
        hasSeed = false
        registered = runCatching {
            sm.registerListener(this, s, SensorManager.SENSOR_DELAY_UI)
        }.getOrDefault(false)
    }

    fun stop() {
        if (!registered) return
        registered = false
        runCatching { sensorManager?.unregisterListener(this) }
        _state.value = HorizonLevelState()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val v = event?.values ?: return
        if (v.size < 3) return
        val gx = v[0]
        val gy = v[1]
        val gz = v[2]

        val gNorm = hypot(hypot(gx.toDouble(), gy.toDouble()), gz.toDouble()).toFloat()
        if (gNorm < 2.0f) return

        // Hide level cleanly when shooting straight down at food/documents or straight up at sky
        val flatRatio = abs(gz) / gNorm
        if (flatRatio > 0.90f) {
            if (_state.value.isActive) {
                _state.value = HorizonLevelState(rollDegrees = 0f, isLevel = false, isActive = false)
            }
            return
        }

        // Map gravity vector into upright screen coordinates for portrait & landscape orientations
        val (sx, sy) = when (displayRotation) {
            Surface.ROTATION_90 -> Pair(-gy, gx)
            Surface.ROTATION_180 -> Pair(-gx, -gy)
            Surface.ROTATION_270 -> Pair(gy, -gx)
            else -> Pair(gx, gy)
        }

        // Deviation from exact upright vertical (sy > 0, sx == 0) -> 0 deg when level
        var rawDeg = Math.toDegrees(atan2(sx.toDouble(), sy.toDouble())).toFloat()
        // Wrap smoothly around nearest 90-degree horizon so tilting slightly doesn't jump
        if (rawDeg > 90f) rawDeg -= 180f
        if (rawDeg < -90f) rawDeg += 180f
        val clamped = rawDeg.coerceIn(-45f, 45f)

        smoothRoll = if (!hasSeed) {
            hasSeed = true
            clamped
        } else {
            smoothRoll + (clamped - smoothRoll) * 0.20f
        }

        val levelNow = abs(smoothRoll) <= 0.85f
        val prev = _state.value
        if (!prev.isActive || prev.isLevel != levelNow || abs(prev.rollDegrees - smoothRoll) >= 0.12f) {
            _state.value = HorizonLevelState(
                rollDegrees = if (abs(smoothRoll) < 0.25f) 0f else smoothRoll,
                isLevel = levelNow,
                isActive = true
            )
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
