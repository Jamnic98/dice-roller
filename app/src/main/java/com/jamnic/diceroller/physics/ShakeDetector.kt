package com.jamnic.diceroller.physics

import com.jamnic.diceroller.geometry.Vec3

/**
 * Pure shake detection over accelerometer samples (m/s^2, device frame).
 *
 * A shake fires when the acceleration-magnitude swing inside a sliding time
 * window exceeds [PhysicsConfig.SHAKE_THRESHOLD] AND the current magnitude
 * has dropped back down from the window peak — so the event fires at the
 * shake's peak, with [ShakeEvent.strength] scaled by the peak swing
 * (0..1, [PhysicsConfig.SHAKE_MAX_SWING] maps to 1.0) and
 * [ShakeEvent.direction] taken from the dominant sample-to-sample
 * acceleration axis. Events are rate-limited by
 * [PhysicsConfig.SHAKE_MIN_INTERVAL_SECONDS]; samples arriving during the
 * cooldown are dropped so stale peaks cannot fire late.
 *
 * No Android imports: the sensor wiring lives in the ui layer.
 */
class ShakeDetector(
    private val threshold: Float = PhysicsConfig.SHAKE_THRESHOLD,
    private val maxSwing: Float = PhysicsConfig.SHAKE_MAX_SWING,
    private val windowSeconds: Float = PhysicsConfig.SHAKE_WINDOW_SECONDS,
    private val minIntervalSeconds: Float = PhysicsConfig.SHAKE_MIN_INTERVAL_SECONDS,
    private val minSamples: Int = PhysicsConfig.SHAKE_MIN_SAMPLES,
    private val peakConfirmDrop: Float = PhysicsConfig.SHAKE_PEAK_CONFIRM_DROP,
) {

    data class ShakeEvent(val strength: Float, val direction: Vec3)

    private data class Sample(val t: Float, val magnitude: Float, val vec: Vec3)

    private val window = ArrayDeque<Sample>()
    private var lastEventTime = Float.NEGATIVE_INFINITY

    /**
     * Feeds one accelerometer sample and returns a [ShakeEvent] if a shake is
     * detected, else null. Timestamps are seconds and must be non-decreasing.
     */
    fun feed(x: Float, y: Float, z: Float, timestampSeconds: Float): ShakeEvent? {
        val vec = Vec3(x, y, z)
        window.addLast(Sample(timestampSeconds, vec.length(), vec))
        while (window.isNotEmpty() && timestampSeconds - window.first().t > windowSeconds) {
            window.removeFirst()
        }
        if (timestampSeconds - lastEventTime < minIntervalSeconds) {
            // Cooldown: drop samples so a stale peak cannot fire late.
            window.clear()
            return null
        }
        if (window.size < minSamples) return null

        var minMag = Float.POSITIVE_INFINITY
        var maxMag = Float.NEGATIVE_INFINITY
        for (s in window) {
            if (s.magnitude < minMag) minMag = s.magnitude
            if (s.magnitude > maxMag) maxMag = s.magnitude
        }
        val swing = maxMag - minMag
        if (swing < threshold) return null
        // Fire at the peak: current magnitude must have dropped back down
        // from the window maximum by a fraction of the threshold.
        val current = window.last().magnitude
        if (maxMag - current < threshold * peakConfirmDrop) return null

        // Direction: dominant axis of the largest sample-to-sample change.
        var bestDelta = 0f
        var bestDir = Vec3.ZERO
        var prev = window.first()
        for (s in window) {
            val d = s.vec - prev.vec
            val len = d.length()
            if (len > bestDelta) {
                bestDelta = len
                bestDir = d
            }
            prev = s
        }
        val direction = if (bestDelta > 1e-6f) bestDir * (1f / bestDelta) else Vec3.X

        val strength = ((swing - threshold) / (maxSwing - threshold)).coerceIn(0f, 1f)
        lastEventTime = timestampSeconds
        window.clear()
        return ShakeEvent(strength, direction)
    }

    fun reset() {
        window.clear()
        lastEventTime = Float.NEGATIVE_INFINITY
    }
}
