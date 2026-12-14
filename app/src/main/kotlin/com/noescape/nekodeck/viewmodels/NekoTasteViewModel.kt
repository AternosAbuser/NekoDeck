package com.noescape.nekodeck.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import com.noescape.nekodeck.db.entities.Song
import com.noescape.nekodeck.ml.NekoTasteEngine
import com.noescape.nekodeck.ml.NekoTasteSnapshot
import com.noescape.nekodeck.ml.TasteFlowMode
import javax.inject.Inject

@HiltViewModel
class NekoTasteViewModel @Inject constructor(
    private val tasteEngine: NekoTasteEngine,
) : ViewModel() {
    val snapshot: StateFlow<NekoTasteSnapshot> = tasteEngine.snapshot

    init {
        viewModelScope.launch {
            tasteEngine.trainAndRefresh(force = false)
        }
    }

    fun retrain() {
        viewModelScope.launch {
            tasteEngine.trainAndRefresh(force = true)
        }
    }

    fun recordFeedback(
        songId: String,
        positive: Boolean,
    ) {
        viewModelScope.launch {
            tasteEngine.recordFeedback(songId = songId, positive = positive)
        }
    }

    fun launchSmartFlow(
        mode: TasteFlowMode,
        onEmpty: () -> Unit = {},
        onQueueReady: (String, List<Song>) -> Unit,
    ) {
        viewModelScope.launch {
            val songs = tasteEngine.generateFlowQueue(mode = mode, limit = 25)
            if (songs.isNotEmpty()) {
                onQueueReady("NekoDeck Flow · ${mode.label}", songs)
            } else {
                onEmpty()
            }
        }
    }
}
