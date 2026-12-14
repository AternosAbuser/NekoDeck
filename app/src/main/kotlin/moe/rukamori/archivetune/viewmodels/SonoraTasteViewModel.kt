package moe.rukamori.archivetune.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.db.entities.Song
import moe.rukamori.archivetune.ml.SonoraTasteEngine
import moe.rukamori.archivetune.ml.SonoraTasteSnapshot
import moe.rukamori.archivetune.ml.TasteFlowMode
import javax.inject.Inject

@HiltViewModel
class SonoraTasteViewModel @Inject constructor(
    private val tasteEngine: SonoraTasteEngine,
) : ViewModel() {
    val snapshot: StateFlow<SonoraTasteSnapshot> = tasteEngine.snapshot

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
                onQueueReady("Sonora Flow · ${mode.label}", songs)
            } else {
                onEmpty()
            }
        }
    }
}
