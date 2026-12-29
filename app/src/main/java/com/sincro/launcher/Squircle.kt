package com.sincro.launcher

import androidx.compose.foundation.shape.GenericShape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** Superelipse |x|^5 + |y|^5 = 1. */
val SquircleShape = GenericShape { size, _ ->
    val steps = 96
    for (step in 0 until steps) {
        val angle = 2 * PI * step / steps
        val c = cos(angle).toFloat()
        val s = sin(angle).toFloat()
        val x = size.width / 2 * (1 + sign(c) * abs(c).pow(0.4f))
        val y = size.height / 2 * (1 + sign(s) * abs(s).pow(0.4f))
        if (step == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}
