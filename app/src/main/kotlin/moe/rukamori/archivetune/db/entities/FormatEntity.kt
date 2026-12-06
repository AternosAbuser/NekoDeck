/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.db.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlin.math.roundToInt

@Entity(tableName = "format")
data class FormatEntity(
    @PrimaryKey val id: String,
    val itag: Int,
    val mimeType: String,
    val codecs: String,
    val bitrate: Int,
    val sampleRate: Int?,
    val contentLength: Long,
    val loudnessDb: Double?,
    val perceptualLoudnessDb: Double? = null,
    val playbackUrl: String?,
    val sourceName: String? = null,
    val sourceId: String? = null,
    val streamVariant: String? = null,
)

fun FormatEntity.containerLabel(): String = mimeType.substringAfter("/").substringBefore(";").uppercase()

fun FormatEntity.isSpatialAudio(): Boolean {
    val rawCodec = codecs.uppercase()
    val rawMime = mimeType.uppercase()
    return rawCodec.contains("EAC3") ||
        rawCodec.contains("EC-3") ||
        rawCodec.contains("AC-4") ||
        rawCodec.contains("AC4") ||
        rawCodec.contains("AC-3") ||
        rawCodec.contains("AC3") ||
        rawCodec.contains("MHA1") ||
        rawCodec.contains("MHM1") ||
        rawCodec.contains("ATMOS") ||
        rawMime.contains("EAC3") ||
        rawMime.contains("EC-3") ||
        rawMime.contains("AC4") ||
        rawMime.contains("AC3")
}

fun FormatEntity.isDolbyAtmos(): Boolean {
    val rawCodec = codecs.uppercase()
    val rawMime = mimeType.uppercase()
    return rawCodec.contains("EAC3-JOC") ||
        rawCodec.contains("EC-3") ||
        rawCodec.contains("EAC3") ||
        rawCodec.contains("AC-4") ||
        rawCodec.contains("AC4") ||
        rawCodec.contains("ATMOS") ||
        rawMime.contains("EAC3-JOC") ||
        rawMime.contains("EAC3") ||
        rawMime.contains("AC4")
}

fun FormatEntity.isAacCodec(): Boolean {
    val rawCodec = codecs.uppercase()
    val rawMime = mimeType.uppercase()
    return rawCodec.contains("AAC") ||
        rawCodec.contains("MP4A") ||
        rawMime.contains("AAC") ||
        rawMime.contains("MP4A") ||
        rawMime.contains("MP4") ||
        rawMime.contains("M4A")
}

fun FormatEntity.codecLabel(): String {
    val rawCodec = codecs.ifBlank { mimeType.substringAfter("/") }.uppercase()
    val rawMime = mimeType.substringAfter("/").substringBefore(";").uppercase()
    val isHiResSampleRate = (sampleRate ?: 0) > 48_000

    return when {
        isDolbyAtmos() -> "DOLBY ATMOS"
        isSpatialAudio() -> "SPATIAL"
        rawCodec.contains("FLAC") || rawCodec.contains("ALAC") || rawMime.contains("FLAC") -> {
            if (isHiResSampleRate) {
                "24/${formattedSampleRate()?.removeSuffix(" kHz") ?: "96"}kHz"
            } else {
                "Lossless"
            }
        }
        rawCodec.contains("OPUS") || rawMime.contains("OPUS") -> "OPUS"
        isAacCodec() -> if (bitrate in 1..128_000) "HE-AAC" else "AAC"
        rawCodec.contains("VORBIS") || rawMime.contains("VORBIS") -> "VORBIS"
        rawCodec.contains("MP3") || rawMime.contains("MPEG") -> "MP3"
        rawMime.isNotBlank() -> rawMime
        else -> rawCodec
    }
}

fun FormatEntity.formattedBitrate(): String? = bitrate.takeIf { it > 0 }?.let { "${it / 1000} kbps" }

fun FormatEntity.formattedSampleRate(): String? =
    sampleRate?.takeIf { it > 0 }?.let {
        "${(it / 100.0).roundToInt() / 10.0} kHz"
    }

fun FormatEntity.formattedFileSize(): String =
    contentLength.takeIf { it > 0 }?.let {
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var size = it.toDouble()
        var unitIndex = 0

        while (size >= 1024.0 && unitIndex < units.lastIndex) {
            size /= 1024.0
            unitIndex++
        }

        var rounded =
            if (size >= 99.95) {
                size.roundToInt().toDouble()
            } else {
                (size * 10.0).roundToInt() / 10.0
            }

        if (rounded >= 1023.95 && unitIndex < units.lastIndex) {
            rounded = 1.0
            unitIndex++
        }

        if (rounded == rounded.toLong().toDouble()) {
            "${rounded.toLong()} ${units[unitIndex]}"
        } else {
            String.format(java.util.Locale.US, "%.1f %s", rounded, units[unitIndex])
        }
    } ?: ""

enum class RatePriority {
    BITRATE_FIRST,
    SAMPLE_RATE_FIRST,
}

fun FormatEntity.autoRateDisplay(priority: RatePriority = RatePriority.BITRATE_FIRST): String {
    val hasBitrate = bitrate > 0
    val hasSampleRate = sampleRate != null && sampleRate > 0

    return when (priority) {
        RatePriority.BITRATE_FIRST -> {
            when {
                hasBitrate -> formattedBitrate() ?: ""
                hasSampleRate -> formattedSampleRate() ?: ""
                else -> "Unknown"
            }
        }

        RatePriority.SAMPLE_RATE_FIRST -> {
            when {
                hasSampleRate -> formattedSampleRate() ?: ""
                hasBitrate -> formattedBitrate() ?: ""
                else -> "Unknown"
            }
        }
    }
}
