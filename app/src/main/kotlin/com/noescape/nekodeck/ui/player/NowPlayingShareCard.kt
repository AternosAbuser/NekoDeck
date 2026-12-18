package com.noescape.nekodeck.ui.player

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.noescape.nekodeck.R
import com.noescape.nekodeck.lyrics.LyricsUtils
import com.noescape.nekodeck.models.MediaMetadata
import com.noescape.nekodeck.utils.ImageBlurUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.betterlyrics.TTMLParser
import java.io.File
import java.io.FileOutputStream

private const val CARD_WIDTH = 1080
private const val CARD_HEIGHT = 1920

object NowPlayingShareCard {
    fun resolveActiveLyricLine(
        rawLyrics: String?,
        positionMs: Long,
    ): String? {
        val source = rawLyrics?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            LyricsUtils.isTtml(source) ->
                TTMLParser
                    .parseDocument(source)
                    .getOrNull()
                    ?.lines
                    ?.lastOrNull { it.timing.startMs <= positionMs && it.text.isNotBlank() }
                    ?.text
            LyricsUtils.isLineSyncedLrc(source) ->
                LyricsUtils
                    .parseLyrics(source)
                    .lastOrNull { !it.isInstrumental && it.time <= positionMs && it.text.isNotBlank() }
                    ?.text
            else -> null
        }
    }

    suspend fun share(
        context: Context,
        mediaMetadata: MediaMetadata,
        currentLyricLine: String? = null,
    ) {
        val artworkBitmap = loadArtwork(context, mediaMetadata.thumbnailUrl)
        val cardFile =
            withContext(Dispatchers.Default) {
                val cardBitmap = renderBitmap(context, mediaMetadata, artworkBitmap, currentLyricLine)
                val dir = File(context.cacheDir, "share_cards").apply { mkdirs() }
                val safeId = mediaMetadata.id.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32)
                val file = File(dir, "nekodeck_card_${safeId}.png")
                FileOutputStream(file).use { out ->
                    cardBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                cardBitmap.recycle()
                file
            }

        val uri =
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.FileProvider",
                cardFile,
            )
        val sendIntent =
            Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        val chooser =
            Intent.createChooser(sendIntent, "Share card").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        context.startActivity(chooser)
    }

    private suspend fun loadArtwork(
        context: Context,
        url: String?,
    ): Bitmap? {
        if (url.isNullOrBlank()) return null
        return runCatching {
            val request =
                ImageRequest
                    .Builder(context)
                    .data(url)
                    .size(720, 720)
                    .allowHardware(false)
                    .build()
            context.imageLoader.execute(request).image?.toBitmap()
        }.getOrNull()
    }

    private fun renderBitmap(
        context: Context,
        mediaMetadata: MediaMetadata,
        artwork: Bitmap?,
        currentLyricLine: String?,
    ): Bitmap {
        val output = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(0xFF10131C.toInt())

        // 1. Heavily blurred (~80) artwork scaled to fill
        if (artwork != null) {
            val thumb = Bitmap.createScaledBitmap(artwork, 160, 160, true)
            val pass1 = ImageBlurUtils.blur(thumb, 40f)
            val blurred = ImageBlurUtils.blur(pass1, 40f)
            val scale = maxOf(CARD_WIDTH.toFloat() / blurred.width, CARD_HEIGHT.toFloat() / blurred.height)
            val drawW = blurred.width * scale
            val drawH = blurred.height * scale
            val left = (CARD_WIDTH - drawW) / 2f
            val top = (CARD_HEIGHT - drawH) / 2f
            val dst = RectF(left, top, left + drawW, top + drawH)
            canvas.drawBitmap(blurred, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            if (thumb !== pass1 && thumb !== blurred) thumb.recycle()
            if (pass1 !== blurred) pass1.recycle()
            blurred.recycle()
        }

        // 2. ~45% dark scrim (keeps blurred artwork color rich, never flat grey)
        val scrimPaint = Paint().apply { color = 0x73000000 }
        canvas.drawRect(0f, 0f, CARD_WIDTH.toFloat(), CARD_HEIGHT.toFloat(), scrimPaint)

        // 3. Center glass card + rounded artwork (inside safe zone y=250..1600)
        val artSize = 640f
        val artLeft = (CARD_WIDTH - artSize) / 2f
        val artTop = 310f
        val artRect = RectF(artLeft, artTop, artLeft + artSize, artTop + artSize)
        val artCorner = 52f

        val shadowPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x55000000
                setShadowLayer(48f, 0f, 24f, 0x88000000.toInt())
            }
        canvas.drawRoundRect(artRect, artCorner, artCorner, shadowPaint)

        val clipPath = Path().apply { addRoundRect(artRect, artCorner, artCorner, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)
        if (artwork != null) {
            val srcSize = minOf(artwork.width, artwork.height)
            val srcLeft = (artwork.width - srcSize) / 2
            val srcTop = (artwork.height - srcSize) / 2
            val srcRect = Rect(srcLeft, srcTop, srcLeft + srcSize, srcTop + srcSize)
            canvas.drawBitmap(artwork, srcRect, artRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else {
            canvas.drawColor(0xFF171E2C.toInt())
        }
        canvas.restore()

        val rimPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                color = 0x44FFFFFF
            }
        canvas.drawRoundRect(artRect, artCorner, artCorner, rimPaint)

        // 4. Title, Artist & optional synced lyric quote
        val textWidth = (CARD_WIDTH - 160)
        val titlePaint =
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                textSize = 62f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
        val titleLayout =
            StaticLayout.Builder
                .obtain(mediaMetadata.title, 0, mediaMetadata.title.length, titlePaint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()

        val titleTop = artTop + artSize + 56f
        canvas.save()
        canvas.translate(80f, titleTop)
        titleLayout.draw(canvas)
        canvas.restore()

        val artistText = mediaMetadata.artists.joinToString(", ") { it.name }.ifBlank { "Unknown Artist" }
        val artistPaint =
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xCCFFFFFF.toInt()
                textSize = 40f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            }
        val artistLayout =
            StaticLayout.Builder
                .obtain(artistText, 0, artistText.length, artistPaint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()

        val artistTop = titleTop + titleLayout.height + 20f
        canvas.save()
        canvas.translate(80f, artistTop)
        artistLayout.draw(canvas)
        canvas.restore()

        val trimmedLyric = currentLyricLine?.trim()?.takeIf { it.isNotEmpty() }
        if (trimmedLyric != null) {
            val quotedLyric = "“$trimmedLyric”"
            val lyricPaint =
                TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xCCFFFFFF.toInt() // 80% white
                    textSize = 40f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                }
            val lyricLayout =
                StaticLayout.Builder
                    .obtain(quotedLyric, 0, quotedLyric.length, lyricPaint, textWidth)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setMaxLines(2)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .build()
            val lyricTop = artistTop + artistLayout.height + 40f
            canvas.save()
            canvas.translate(80f, lyricTop)
            lyricLayout.draw(canvas)
            canvas.restore()
        }

        // 5. Footer: small NekoDeck mascot + name inside IG Story safe zone (~y=1500)
        val brandPaint =
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xE6FFFFFF.toInt()
                textSize = 34f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
        val brandText = "NekoDeck"
        val brandWidth = brandPaint.measureText(brandText)
        val iconSize = 44
        val gap = 16
        val totalFooterWidth = iconSize + gap + brandWidth
        val footerStartX = (CARD_WIDTH - totalFooterWidth) / 2f
        val footerCenterY = 1500f

        ContextCompat.getDrawable(context, R.drawable.ic_neko_mascot)?.let { mascot ->
            val iconTop = (footerCenterY - iconSize / 2f).toInt()
            val iconLeft = footerStartX.toInt()
            mascot.setBounds(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize)
            mascot.draw(canvas)
        }
        val textMetrics = brandPaint.fontMetrics
        val baselineY = footerCenterY - (textMetrics.ascent + textMetrics.descent) / 2f
        canvas.drawText(brandText, footerStartX + iconSize + gap, baselineY, brandPaint)

        return output
    }
}
