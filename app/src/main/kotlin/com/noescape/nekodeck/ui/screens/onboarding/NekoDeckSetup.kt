package com.noescape.nekodeck.ui.screens.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.noescape.nekodeck.LocalAnimationsDisabled
import com.noescape.nekodeck.R
import com.noescape.nekodeck.ui.component.NekoDeckContinuousShape
import com.noescape.nekodeck.ui.component.nekodeckGlassRim
import com.noescape.nekodeck.onboarding.*

/** A single setup shell keeps progress and navigation visible on every step. */
@Composable
internal fun NekoDeckSetup(
    state: OnboardingUiState,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onPermission: (OnboardingPermissionAction) -> Unit,
    onCommunity: (OnboardingCommunityActionUiModel) -> Unit,
    padding: PaddingValues,
) {
    BackHandler(enabled = state.currentPage > 0, onBack = onBack)
    val colors = MaterialTheme.colorScheme
    val reducedMotion = LocalAnimationsDisabled.current
    val currentPage = state.pages[state.currentPage]

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .background(Brush.verticalGradient(listOf(colors.surfaceContainer, colors.surface)))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.nekodeck_setup_brand), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.nekodeck_setup_progress, state.currentPage + 1, state.pages.size),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                state.pages.forEachIndexed { index, _ ->
                    Surface(
                        modifier = Modifier.weight(if (index == state.currentPage) 1.6f else 1f).height(4.dp),
                        shape = RoundedCornerShape(50),
                        color = if (index <= state.currentPage) colors.primary else colors.outlineVariant,
                    ) {}
                }
            }
        }

        AnimatedContent(
            targetState = currentPage,
            modifier = Modifier.weight(1f).widthIn(max = 600.dp).fillMaxWidth(),
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    (fadeIn(tween(240)) + scaleIn(tween(310, easing = LinearOutSlowInEasing), initialScale = 0.96f)) togetherWith
                        fadeOut(tween(115))
                }
            },
            contentKey = { it.id },
            label = "setupPage",
        ) { page ->
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val heroShape = NekoDeckContinuousShape(topStart = 36.dp, topEnd = 36.dp, bottomStart = 18.dp, bottomEnd = 36.dp)
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .background(Brush.linearGradient(listOf(colors.primaryContainer, colors.secondaryContainer)), heroShape)
                        .nekodeckGlassRim(heroShape)
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(shape = MaterialTheme.shapes.large, color = colors.surface.copy(alpha = 0.72f)) {
                        if (page.id == OnboardingPageId.WELCOME) {
                            Image(
                                painter = painterResource(R.drawable.ic_neko_mascot),
                                contentDescription = null,
                                modifier = Modifier.padding(12.dp).size(40.dp),
                            )
                        } else {
                            Icon(
                                painter = painterResource(page.iconResId),
                                contentDescription = null,
                                modifier = Modifier.padding(14.dp).size(34.dp),
                                tint = colors.primary,
                            )
                        }
                    }
                    Text(
                        text = stringResource(when (page.id) {
                            OnboardingPageId.WELCOME -> R.string.nekodeck_setup_welcome
                            OnboardingPageId.PERMISSIONS -> R.string.nekodeck_setup_permissions
                            OnboardingPageId.LOGIN -> R.string.nekodeck_setup_login
                            OnboardingPageId.COMMUNITY -> R.string.nekodeck_setup_ready
                        }),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onPrimaryContainer,
                    )
                    Text(
                        text = stringResource(if (page.id == OnboardingPageId.PERMISSIONS) R.string.nekodeck_setup_permission_note else page.subtitleResId),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onPrimaryContainer,
                    )
                }

                when (page.id) {
                    OnboardingPageId.WELCOME -> Unit
                    OnboardingPageId.PERMISSIONS -> {
                        val (optional, other) = state.permissions.partition {
                            it.action != null || it.status == OnboardingPermissionStatus.ALLOWED
                        }
                        optional.forEach { PermissionCard(it, onPermission) }
                        if (other.isNotEmpty()) {
                            var showDetails by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
                            TextButton(onClick = { showDetails = !showDetails }) {
                                Text(stringResource(if (showDetails) R.string.nekodeck_setup_hide_details else R.string.nekodeck_setup_show_details))
                            }
                            if (showDetails) other.forEach { PermissionCard(it, onPermission) }
                        }
                    }
                    OnboardingPageId.LOGIN -> {
                        state.loginBenefits.forEach { benefit ->
                            SetupRow(benefit.iconResId, stringResource(benefit.titleResId), stringResource(benefit.descriptionResId))
                        }
                        FilledTonalButton(onClick = onLogin, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(stringResource(R.string.login))
                        }
                    }
                    OnboardingPageId.COMMUNITY -> {
                        state.communityActions.forEach { action ->
                            Surface(onClick = { onCommunity(action) }, shape = MaterialTheme.shapes.large) {
                                SetupRow(action.iconResId, stringResource(action.titleResId), stringResource(action.descriptionResId))
                            }
                        }
                    }
                }
            }
        }

        Surface(color = colors.surfaceContainerLow, border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.48f)),
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)) {
            Row(
                modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.currentPage > 0) {
                    OutlinedIconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.arrow_back), stringResource(R.string.back_button_desc))
                    }
                }
                Button(onClick = onNext, modifier = Modifier.weight(1f).heightIn(min = 54.dp)) {
                    Text(stringResource(when {
                        state.currentPage == state.pages.lastIndex -> R.string.nekodeck_setup_start
                        currentPage.id == OnboardingPageId.LOGIN -> R.string.nekodeck_setup_continue_to_finish
                        else -> R.string.nekodeck_setup_continue
                    }))
                    Spacer(Modifier.width(10.dp))
                    Icon(painterResource(R.drawable.arrow_forward), null)
                }
            }
        }
    }
}

@Composable
private fun PermissionCard(
    permission: OnboardingPermissionUiModel,
    onPermission: (OnboardingPermissionAction) -> Unit,
) {
    SetupRow(permission.iconResId, stringResource(permission.titleResId), stringResource(permission.descriptionResId)) {
        val action = permission.action
        if (action != null) {
            FilledTonalButton(onClick = { onPermission(action) }) {
                Text(stringResource(R.string.nekodeck_setup_manage))
            }
        } else {
            Text(
                stringResource(if (permission.status == OnboardingPermissionStatus.UNAVAILABLE) R.string.nekodeck_setup_unavailable else R.string.nekodeck_setup_available),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun SetupRow(
    icon: Int,
    title: String,
    description: String,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(painterResource(icon), null, tint = colors.primary, modifier = Modifier.size(24.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                action?.invoke()
            }
        }
    }
}
