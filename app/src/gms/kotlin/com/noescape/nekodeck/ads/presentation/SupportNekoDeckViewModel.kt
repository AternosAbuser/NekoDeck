/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.noescape.nekodeck.ads.presentation

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import com.noescape.nekodeck.ads.domain.OpenSupportPageUseCase
import com.noescape.nekodeck.ads.domain.SupportPageOpenResult
import javax.inject.Inject

internal sealed interface SupportNekoDeckScreenState {
    @Immutable
    data object Loading : SupportNekoDeckScreenState

    @Immutable
    data object Success : SupportNekoDeckScreenState

    @Immutable
    data object Empty : SupportNekoDeckScreenState

    @Immutable
    data class Error(
        val reason: SupportNekoDeckError,
    ) : SupportNekoDeckScreenState
}

internal enum class SupportNekoDeckError {
    PageUnavailable,
}

internal enum class SupportNekoDeckUiEvent {
    OpenFailed,
}

@HiltViewModel
internal class SupportNekoDeckViewModel
    @Inject
    constructor(
        private val openSupportPage: OpenSupportPageUseCase,
    ) : ViewModel() {
        private val _screenState =
            MutableStateFlow<SupportNekoDeckScreenState>(SupportNekoDeckScreenState.Success)
        val screenState: StateFlow<SupportNekoDeckScreenState> = _screenState.asStateFlow()

        private val eventChannel = Channel<SupportNekoDeckUiEvent>(Channel.BUFFERED)
        val events = eventChannel.receiveAsFlow()

        fun onSupportArchiveTuneClick() {
            if (_screenState.value is SupportNekoDeckScreenState.Loading) return
            _screenState.value = SupportNekoDeckScreenState.Loading
            when (openSupportPage()) {
                SupportPageOpenResult.Opened -> {
                    _screenState.value = SupportNekoDeckScreenState.Success
                }

                SupportPageOpenResult.Unavailable -> {
                    _screenState.value =
                        SupportNekoDeckScreenState.Error(SupportNekoDeckError.PageUnavailable)
                    eventChannel.trySend(SupportNekoDeckUiEvent.OpenFailed)
                }
            }
        }
    }
