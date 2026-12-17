/*
 * NekoDeck (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package com.noescape.nekodeck.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring

internal object SonoraMotion {
    const val BackdropCrossfadeMs = 300
    const val ContourShimmerDurationMs = 5000

    fun <T> sheetSpring() =
        spring<T>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 220f,
        )

    fun <T> coverSpring() =
        spring<T>(
            dampingRatio = 0.72f,
            stiffness = 380f,
        )

    fun <T> buttonSpring() =
        spring<T>(
            dampingRatio = 0.8f,
            stiffness = 420f,
        )

    fun <T> glowSpring() =
        spring<T>(
            dampingRatio = 0.85f,
            stiffness = 320f,
        )
}

// Opening response from Lunaris Launcher3's ColorOS window transition.
internal fun <T> colorOsOpenSpring() = spring<T>(dampingRatio = 1.04f, stiffness = 420f)
