/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector

/**
 * Spatial / Dolby Atmos and AAC format capability & MediaCodec configuration
 * helpers ported from LastWave's spatial audio pipeline.
 */
@OptIn(UnstableApi::class)
object SpatialAudioSupport {

    private val PLATFORM_ATMOS_MIMES = setOf(
        "audio/eac3-joc",
        "audio/ac4",
        "audio/mha1",
        "audio/mhm1",
    )

    fun hasPlatformAtmosDecoder(): Boolean = runCatching {
        val codecList = MediaCodecList(MediaCodecList.ALL_CODECS)
        codecList.codecInfos.any { info ->
            !info.isEncoder && info.supportedTypes.any { type ->
                type.lowercase() in PLATFORM_ATMOS_MIMES
            }
        }
    }.getOrDefault(false)

    fun isSpatialAudioSupportedOnDevice(context: Context): Boolean {
        if (hasPlatformAtmosDecoder()) return true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S_V2) return false
        val audioManager = context.getSystemService(AudioManager::class.java) ?: return false
        val spatializer = audioManager.spatializer
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .setSpatializationBehavior(AudioAttributes.SPATIALIZATION_BEHAVIOR_AUTO)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(48_000)
            .setChannelMask(AudioFormat.CHANNEL_OUT_5POINT1)
            .build()
        return spatializer.isEnabled && spatializer.isAvailable && spatializer.canBeSpatialized(attrs, format)
    }

    fun isSpatialMime(mimeType: String?): Boolean {
        val lower = mimeType?.lowercase().orEmpty()
        return lower in PLATFORM_ATMOS_MIMES ||
            lower.contains("eac3") ||
            lower.contains("ec-3") ||
            lower.contains("ac-3") ||
            lower.contains("ac3") ||
            lower.contains("ac4") ||
            lower.contains("mha1") ||
            lower.contains("mhm1")
    }

    fun isAacMime(mimeType: String?, codecs: String? = null): Boolean {
        val mime = mimeType?.lowercase().orEmpty()
        val codec = codecs?.lowercase().orEmpty()
        return mime.contains("aac") ||
            mime == "audio/mp4" ||
            mime == "audio/m4a" ||
            codec.contains("mp4a") ||
            codec.contains("aac")
    }

    fun isUsbOutputConnected(audioManager: AudioManager?): Boolean {
        if (audioManager == null) return false
        return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { device ->
            device.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                device.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                device.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
    }

    /**
     * Configures the platform Dolby/Spatial MediaCodec decoder format.
     * When routing to a 2-channel USB DAC or on endpoints where the system Spatializer
     * cannot spatialize the stream, instructs the decoder to fold the spatial mix into
     * 2-channel stereo with hardware dialogue normalization and DRC.
     */
    fun configureDolbySpatialMediaFormat(
        context: Context,
        mediaFormat: MediaFormat,
        format: Format,
    ) {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val isUsbDac = isUsbOutputConnected(audioManager)
        val canSpatialize = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2 && audioManager != null) {
            val sp = audioManager.spatializer
            val attr = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .setSpatializationBehavior(AudioAttributes.SPATIALIZATION_BEHAVIOR_AUTO)
                .build()
            val fmt = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(format.sampleRate.takeIf { it > 0 } ?: 48_000)
                .setChannelMask(AudioFormat.CHANNEL_OUT_5POINT1)
                .build()
            sp.isEnabled && sp.isAvailable && sp.canBeSpatialized(attr, fmt)
        } else {
            false
        }
        if (isUsbDac || !canSpatialize) {
            mediaFormat.setInteger(MediaFormat.KEY_MAX_OUTPUT_CHANNEL_COUNT, 2)
        }
    }

    fun createSpatialAudioRenderer(
        context: Context,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
    ): Renderer =
        object : MediaCodecAudioRenderer(
            context,
            mediaCodecSelector,
            enableDecoderFallback,
            eventHandler,
            eventListener,
            audioSink,
        ) {
            override fun supportsFormat(
                selector: MediaCodecSelector,
                format: Format,
            ): Int {
                if (!isSpatialMime(format.sampleMimeType)) {
                    return RendererCapabilities.create(C.FORMAT_UNSUPPORTED_TYPE)
                }
                return super.supportsFormat(selector, format)
            }

            override fun getMediaFormat(
                format: Format,
                codecMimeType: String,
                codecMaxInputSize: Int,
                codecOperatingRate: Float,
            ): MediaFormat {
                val mediaFormat = super.getMediaFormat(
                    format,
                    codecMimeType,
                    codecMaxInputSize,
                    codecOperatingRate,
                )
                configureDolbySpatialMediaFormat(context, mediaFormat, format)
                return mediaFormat
            }
        }
}
