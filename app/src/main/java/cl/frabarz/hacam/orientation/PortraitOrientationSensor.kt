package cl.frabarz.hacam.orientation

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/** Reports gravity-driven portrait flips so the app can rotate without system auto-rotate. */
class PortraitOrientationSensor(
    context: Context,
    private val onOrientationChanged: (PortraitOrientation) -> Unit,
) : SensorEventListener {
    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = sensorManager?.let { manager ->
        manager.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    }
    private val tracker = PortraitOrientationTracker()
    private var reported = PortraitOrientation.NORMAL

    fun start() {
        val manager = sensorManager ?: return
        val active = sensor ?: return
        manager.registerListener(this, active, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val next = tracker.update(event.values[0], event.values[1], event.values[2])
        if (next != reported) {
            reported = next
            onOrientationChanged(next)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
