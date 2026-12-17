package com.noescape.nekodeck.playback

import com.noescape.nekodeck.ml.SteerChipPreset
import com.noescape.nekodeck.ml.SteerPresets
import com.noescape.nekodeck.ml.SteerQueuePartition
import com.noescape.nekodeck.ml.SteerableQueueItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SteerSessionControllerTest {
    @Test
    fun debounceCancelsPreviousSteerAndAppliesOnlyLatest() = runBlocking {
        val controller = SteerSessionController(debounceMs = 120L)
        val executed = mutableListOf<String>()

        controller.applySteer(SteerPresets.fromChip(SteerChipPreset.MORE_ENERGY), this) {
            executed.add(it.id)
        }
        delay(40L)
        controller.applySteer(SteerPresets.fromChip(SteerChipPreset.CHILL_IT_DOWN), this) {
            executed.add(it.id)
        }

        delay(220L)
        assertEquals(listOf("chip_chill"), executed)
        assertEquals("chip_chill", controller.activeSteer.value?.id)
    }

    @Test
    fun steerExpiresAfter12AutoRecommendedTracks() {
        val controller = SteerSessionController(debounceMs = 0L)
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        controller.applySteer(SteerPresets.fromChip(SteerChipPreset.SURPRISE_ME), scope) {}

        repeat(11) {
            controller.onRecommendedTrackEntered()
            assertNotNull(controller.activeSteer.value)
        }
        assertEquals(1, controller.activeSteer.value?.maxTracksRemaining)

        controller.onRecommendedTrackEntered()
        assertNull(controller.activeSteer.value)
    }

    @Test
    fun steerExpiresOnExplicitQueueClearAndServiceDestroy() = runBlocking {
        val controller = SteerSessionController(debounceMs = 0L)
        controller.applySteer(SteerPresets.fromChip(SteerChipPreset.MORE_ENERGY), this) {}
        assertNotNull(controller.activeSteer.value)

        controller.onExplicitQueueStarted()
        assertNull(controller.activeSteer.value)

        controller.applySteer(SteerPresets.fromChip(SteerChipPreset.BACK_TO_FAVORITES), this) {}
        assertNotNull(controller.activeSteer.value)

        var normalRefilled = false
        controller.clearSteer(this) { normalRefilled = true }
        yield()
        assertNull(controller.activeSteer.value)
        assertTrue(normalRefilled)

        controller.applySteer(SteerPresets.fromChip(SteerChipPreset.CHILL_IT_DOWN), this) {}
        assertNotNull(controller.activeSteer.value)
        controller.onServiceDestroy()
        assertNull(controller.activeSteer.value)
    }

    @Test
    fun skipWhileSteeringRecordsSessionSkippedIdOnly() = runBlocking {
        val controller = SteerSessionController(debounceMs = 0L)
        controller.applySteer(SteerPresets.fromChip(SteerChipPreset.MORE_ENERGY), this) {}

        assertTrue(controller.recordSessionSkip("song_abc"))
        assertTrue(controller.activeSteer.value?.sessionSkippedIds?.contains("song_abc") == true)
    }

    @Test
    fun queuePartitionPreservesManualAndExplicitItems() {
        val queue =
            listOf(
                SteerableQueueItem("played_1", isRecommended = false),
                SteerableQueueItem("current", isRecommended = false),
                SteerableQueueItem("manual_next", isRecommended = false),
                SteerableQueueItem("auto_old_1", isRecommended = true),
                SteerableQueueItem("explicit_album_track", isRecommended = false),
                SteerableQueueItem("auto_old_2", isRecommended = true),
            )

        val updated =
            SteerQueuePartition.replaceUpcomingAutoRecommended(
                items = queue,
                currentIndex = 1,
                replacement = listOf(SteerableQueueItem("steered_new", isRecommended = true)),
            )

        assertEquals(
            listOf("played_1", "current", "manual_next", "explicit_album_track", "steered_new"),
            updated.map { it.mediaId },
        )
    }
}
