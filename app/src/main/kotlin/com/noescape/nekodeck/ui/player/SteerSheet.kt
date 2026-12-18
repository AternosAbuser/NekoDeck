/*
 * NekoDeck (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package com.noescape.nekodeck.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noescape.nekodeck.R
import com.noescape.nekodeck.ai.AiSteerTranslator
import com.noescape.nekodeck.ml.SteerChipPreset
import com.noescape.nekodeck.ml.SteerLanguageDetector
import com.noescape.nekodeck.ml.SteerPresets
import com.noescape.nekodeck.ml.SteerProfile
import com.noescape.nekodeck.ui.component.NekoDeckContinuousShape
import com.noescape.nekodeck.ui.theme.SonoraSpacing
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SteerSheet(
    activeSteer: SteerProfile?,
    currentSongTitle: String?,
    currentArtistNames: String?,
    currentArtistIds: List<String>,
    learnedArtistLanguages: Map<String, String>,
    onApplySteer: (SteerProfile) -> Unit,
    onClearSteer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var promptText by remember { mutableStateOf("") }
    var isTranslating by remember { mutableStateOf(false) }
    var showNoMatchHint by remember { mutableStateOf(false) }

    val submitCustomPrompt: () -> Unit = {
        val trimmed = promptText.trim()
        if (trimmed.isNotEmpty() && !isTranslating) {
            isTranslating = true
            showNoMatchHint = false
            scope.launch {
                val profile =
                    AiSteerTranslator.translate(
                        context = context,
                        request = trimmed,
                        currentSongTitle = currentSongTitle,
                        currentArtistName = currentArtistNames,
                    )
                isTranslating = false
                if (!profile.isNeutral) {
                    onApplySteer(profile)
                    onDismiss()
                } else {
                    showNoMatchHint = true
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = NekoDeckContinuousShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SonoraSpacing.ExtraLarge)
                    .navigationBarsPadding()
                    .padding(bottom = SonoraSpacing.ExtraLarge),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Steer your queue",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    Spacer(Modifier.height(SonoraSpacing.ExtraSmall))
                    Text(
                        text = "Bends upcoming auto-added tracks",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.64f),
                    )
                }
                if (activeSteer != null) {
                    TextButton(
                        onClick = {
                            onClearSteer()
                            onDismiss()
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Clear")
                    }
                }
            }

            Spacer(Modifier.height(SonoraSpacing.Large))

            val chipShape = remember { NekoDeckContinuousShape(16.dp) }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SonoraSpacing.Small),
                verticalArrangement = Arrangement.spacedBy(SonoraSpacing.Small),
            ) {
                SteerChipPreset.entries.forEach { preset ->
                    val presetProfile =
                        remember(preset, currentSongTitle, currentArtistIds, learnedArtistLanguages) {
                            SteerPresets.fromChip(
                                preset = preset,
                                currentSongTitle = currentSongTitle,
                                currentArtistIds = currentArtistIds,
                                learnedArtistLanguages = learnedArtistLanguages,
                            )
                        }
                    val selected = activeSteer?.id == presetProfile.id
                    val chipLabel =
                        if (preset == SteerChipPreset.LANGUAGE_LOCK) {
                            val detected = presetProfile.languageFilter
                            if (detected != null) {
                                "Only ${SteerLanguageDetector.displayLabel(detected)}"
                            } else {
                                preset.label
                            }
                        } else {
                            preset.label
                        }
                    FilterChip(
                        selected = selected,
                        onClick = {
                            if (selected) {
                                onClearSteer()
                            } else {
                                onApplySteer(presetProfile)
                            }
                            onDismiss()
                        },
                        label = { Text(chipLabel) },
                        shape = chipShape,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    )
                }
            }

            Spacer(Modifier.height(SonoraSpacing.Large))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SonoraSpacing.Small),
            ) {
                OutlinedTextField(
                    value = promptText,
                    onValueChange = {
                        promptText = it
                        if (showNoMatchHint) showNoMatchHint = false
                    },
                    placeholder = { Text("e.g. 90s rainy night drive") },
                    singleLine = true,
                    shape = chipShape,
                    enabled = !isTranslating,
                    isError = showNoMatchHint,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitCustomPrompt() }),
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = submitCustomPrompt,
                    enabled = promptText.isNotBlank() && !isTranslating,
                    shape = chipShape,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    if (isTranslating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.discover_tune),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(SonoraSpacing.ExtraSmall))
                        Text("Apply")
                    }
                }
            }
            if (showNoMatchHint) {
                Spacer(Modifier.height(SonoraSpacing.Small))
                Text(
                    text = "Try mood, tempo, or language words (e.g. chill, workout, punjabi)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
