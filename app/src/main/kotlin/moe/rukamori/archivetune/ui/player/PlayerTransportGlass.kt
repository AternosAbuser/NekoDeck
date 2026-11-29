/*
 * Sonora Unified Liquid Glass Player Deck.
 * Wraps track info, seekbar, audio badge, and transport controls in one sculptural
 * refractive glass console sampling only the player's artwork backdrop.
 */
package moe.rukamori.archivetune.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import moe.rukamori.archivetune.ui.component.FloatingBarGlassBackground
import moe.rukamori.archivetune.ui.component.SonoraContinuousShape

@Composable
internal fun PlayerTransportGlass(
    hazeState: HazeState?,
    content: @Composable () -> Unit,
) {
    if (hazeState == null) {
        content()
        return
    }
    val shape = remember { SonoraContinuousShape(34.dp) }
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .shadow(
                    elevation = 16.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = 0.32f),
                    spotColor = Color.Black.copy(alpha = 0.28f),
                ).clip(shape),
    ) {
        FloatingBarGlassBackground(
            hazeState = hazeState,
            shape = shape,
            pureBlack = false,
            artworkGlass = true,
            modifier = Modifier.matchParentSize(),
        )
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 14.dp),
        ) {
            content()
        }
    }
}
