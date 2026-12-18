/*
 * NekoDeck (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package com.noescape.nekodeck.ai

import android.content.Context
import com.noescape.nekodeck.constants.AiApiKeyKey
import com.noescape.nekodeck.constants.AiCustomEndpointKey
import com.noescape.nekodeck.constants.AiCustomModelKey
import com.noescape.nekodeck.constants.AiProvider
import com.noescape.nekodeck.constants.AiProviderKey
import com.noescape.nekodeck.constants.AiRequestParametersKey
import com.noescape.nekodeck.constants.AiSelectedModelKey
import com.noescape.nekodeck.ml.SteerLanguageDetector
import com.noescape.nekodeck.ml.SteerProfile
import com.noescape.nekodeck.ml.SteerSource
import com.noescape.nekodeck.utils.dataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.json.JSONObject

/**
 * Translates natural-language Steer requests into [SteerProfile] parameters.
 * Privacy: sends only the typed request plus current track title & artist.
 * Falls back to local keyword parsing when AI is unconfigured, times out, or fails.
 */
object AiSteerTranslator {
    private const val TIMEOUT_MS = 4_500L

    suspend fun translate(
        context: Context,
        request: String,
        currentSongTitle: String?,
        currentArtistName: String?,
    ): SteerProfile {
        val trimmed = request.trim()
        if (trimmed.isEmpty()) return SteerProfile.Neutral

        val config = readAiConfig(context)
        if (!config.canCallApi) {
            return localFallback(trimmed)
        }

        val userPayload =
            JSONObject()
                .put("request", trimmed)
                .put("currentTitle", currentSongTitle.orEmpty())
                .put("currentArtist", currentArtistName.orEmpty())
                .toString()

        val systemPrompt =
            """
            You map a music listener's short queue-steering request into JSON parameters.
            Return ONLY a single valid JSON object with no markdown or explanation:
            {
              "label": "short 2-4 word pill label",
              "energyDelta": float in [-1.0, 1.0],
              "noveltyBias": float in [-1.0, 1.0],
              "markovWeightMultiplier": float in [0.0, 2.0],
              "diversityPenalty": float in [0.02, 0.25],
              "languageFilter": string or null (e.g. "punjabi", "hindi", "english", or null),
              "includeKeywords": array of up to 6 lowercase mood/genre/style words,
              "excludeKeywords": array of up to 4 lowercase words to avoid,
              "searchQueryHint": short YouTube Music search phrase or null
            }
            """.trimIndent()

        val raw =
            withTimeoutOrNull(TIMEOUT_MS) {
                runCatching {
                    AiTextService.complete(
                        config = config,
                        systemPrompt = systemPrompt,
                        userPrompt = userPayload,
                        temperature = 0.2,
                        maxTokens = 300,
                    )
                }.getOrNull()
            } ?: return localFallback(trimmed)

        return parseAiJson(raw, trimmed) ?: localFallback(trimmed)
    }

    internal fun parseAiJson(
        raw: String,
        originalRequest: String,
    ): SteerProfile? =
        runCatching {
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val obj = Json.parseToJsonElement(raw.substring(start, end + 1)).jsonObject

            val label =
                obj["label"]?.jsonPrimitive?.contentOrNull
                    ?.trim()
                    ?.ifBlank { originalRequest.take(28) }
                    ?.take(32)
                    ?: originalRequest.take(28)
            val energyDelta = (obj["energyDelta"]?.jsonPrimitive?.doubleOrNull ?: 0.0).toFloat().coerceIn(-1f, 1f)
            val noveltyBias = (obj["noveltyBias"]?.jsonPrimitive?.doubleOrNull ?: 0.0).toFloat().coerceIn(-1f, 1f)
            val markov = (obj["markovWeightMultiplier"]?.jsonPrimitive?.doubleOrNull ?: 1.0).toFloat().coerceIn(0f, 2f)
            val diversity =
                (obj["diversityPenalty"]?.jsonPrimitive?.doubleOrNull ?: SteerProfile.DEFAULT_DIVERSITY_PENALTY.toDouble())
                    .toFloat()
                    .coerceIn(0.02f, 0.25f)
            val rawLang = obj["languageFilter"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
            val languageFilter =
                rawLang.takeIf {
                    it.isNotEmpty() &&
                        it != "null" &&
                        it != "latin" &&
                        it != SteerLanguageDetector.UNKNOWN
                }
            val include = jsonStringList(obj, "includeKeywords", maxItems = 6)
            val exclude = jsonStringList(obj, "excludeKeywords", maxItems = 4)
            val searchHint =
                obj["searchQueryHint"]?.jsonPrimitive?.contentOrNull
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() && it != "null" }
                    ?: originalRequest.take(64)

            SteerProfile(
                id = "ai_${originalRequest.lowercase().hashCode()}",
                label = label,
                source = SteerSource.AI_TEXT,
                energyDelta = energyDelta,
                noveltyBias = noveltyBias,
                markovWeightMultiplier = markov,
                diversityPenalty = diversity,
                languageFilter = languageFilter,
                includeKeywords = include,
                excludeKeywords = exclude,
                searchQueryHint = searchHint,
            )
        }.getOrNull()

    internal fun localFallback(request: String): SteerProfile {
        val lower = request.lowercase()
        val highEnergyCues = listOf("energy", "hype", "gym", "workout", "party", "fast", "pump", "bhangra", "dance", "edm")
        val chillCues = listOf("chill", "calm", "sleep", "slow", "rain", "rainy", "night", "lofi", "lo-fi", "acoustic", "soft", "sad")
        val discoveryCues = listOf("surprise", "new", "discover", "fresh", "random")
        val familiarCues = listOf("favorite", "favorites", "favourite", "classic", "old", "nostalgia")

        val energyDelta =
            when {
                highEnergyCues.any { it in lower } -> 0.75f
                chillCues.any { it in lower } -> -0.75f
                else -> 0f
            }
        val noveltyBias =
            when {
                discoveryCues.any { it in lower } -> 0.75f
                familiarCues.any { it in lower } -> -0.7f
                else -> 0f
            }
        val languageFilter =
            when {
                "punjabi" in lower -> "punjabi"
                "hindi" in lower || "bollywood" in lower -> "hindi"
                "english" in lower -> "english"
                "korean" in lower || "kpop" in lower || "k-pop" in lower -> "korean"
                "japanese" in lower || "jpop" in lower || "anime" in lower -> "japanese"
                else -> null
            }
        val keywords =
            lower
                .split(Regex("[^a-z0-9]+"))
                .filter { it.length >= 3 }
                .distinct()
                .take(6)

        val hasAnySignal =
            energyDelta != 0f || noveltyBias != 0f || languageFilter != null || keywords.isNotEmpty()
        return SteerProfile(
            id = "local_${lower.hashCode()}",
            label = request.trim().take(28),
            source = SteerSource.LOCAL_PARSE,
            energyDelta = energyDelta,
            noveltyBias = noveltyBias,
            languageFilter = languageFilter,
            includeKeywords = keywords,
            searchQueryHint = request.trim().take(64).takeIf { hasAnySignal },
        )
    }

    private fun jsonStringList(
        obj: JsonObject,
        key: String,
        maxItems: Int,
    ): List<String> {
        val arr = runCatching { obj[key]?.jsonArray }.getOrNull() ?: return emptyList()
        return arr.take(maxItems).mapNotNull { el ->
            el.jsonPrimitive.contentOrNull?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        }
    }

    private suspend fun readAiConfig(context: Context): AiServiceConfig {
        val prefs = context.dataStore.data.first()
        val provider =
            prefs[AiProviderKey]?.let { raw ->
                runCatching { AiProvider.valueOf(raw) }.getOrNull()
            } ?: AiProvider.NONE
        return AiServiceConfig(
            provider = provider,
            apiKey = prefs[AiApiKeyKey].orEmpty(),
            customEndpoint = prefs[AiCustomEndpointKey].orEmpty(),
            requestParameters = prefs[AiRequestParametersKey].orEmpty(),
            model =
                if (provider == AiProvider.CUSTOM) {
                    prefs[AiCustomModelKey].orEmpty()
                } else {
                    prefs[AiSelectedModelKey].orEmpty()
                },
        )
    }
}
