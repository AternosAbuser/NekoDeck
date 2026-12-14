/*
 * Sonora Unified Liquid Glass Player Deck.
 * Wraps track info, seekbar, audio badge, and transport controls in one sculptural
 * refractive glass console sampling only the player's artwork backdrop.
 */
package moe.rukamori.archivetune.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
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
    artworkGlass: Boolean,
    fillHeight: Boolean,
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
                .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
                .padding(horizontal = 10.dp, vertical = if (fillHeight) 2.dp else 6.dp)
                .shadow(
                    elevation = 14.dp,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(34.dp),
                    ambientColor = Color.Black.copy(alpha = 0.28f),
                    spotColor = Color.Black.copy(alpha = 0.24f),
                ).clip(shape),
    ) {
        FloatingBarGlassBackground(
            hazeState = hazeState,
            shape = shape,
            pureBlack = false,
            artworkGlass = artworkGlass,
            modifier = Modifier.matchParentSize(),
        )
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = if (fillHeight) 5.dp else 12.dp),
        ) {
            content()
        }
    }
}
