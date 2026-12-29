package app.halo.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Ressort amorti résolu analytiquement : stable quel que soit le pas de temps (60, 90, 120 Hz
 * ou image perdue), et qui s'arrête vraiment une fois au repos pour ne plus rien consommer.
 */
class Spring(
    initial: Float,
    var stiffness: Float = 380f,
    var damping: Float = 0.8f,
    private val epsilon: Float = 0.01f,
) {
    var value = initial
        private set
    var target = initial
    var velocity = 0f

    val atRest: Boolean get() = value == target && velocity == 0f

    fun snap(v: Float) { value = v; target = v; velocity = 0f }

    /** Avance de [dt] secondes. Renvoie vrai si le ressort bouge encore. */
    fun step(dt: Float): Boolean {
        if (atRest) return false
        if (!dt.isFinite() || dt <= 0f) return true
        val w = sqrt(stiffness)
        val x0 = value - target
        val v0 = velocity
        if (damping < 1f) {
            val wd = w * sqrt(1f - damping * damping)
            val a = damping * w
            val b = (v0 + a * x0) / wd
            val e = exp(-a * dt)
            val c = cos(wd * dt)
            val s = sin(wd * dt)
            value = target + e * (x0 * c + b * s)
            velocity = e * ((b * wd - a * x0) * c - (x0 * wd + a * b) * s)
        } else {
            val b = v0 + w * x0
            val e = exp(-w * dt)
            value = target + (x0 + b * dt) * e
            velocity = (v0 - w * b * dt) * e
        }
        if (abs(value - target) < epsilon && abs(velocity) < epsilon * 20f) snap(target)
        return !atRest
    }
}
