# Steer — Session Queue Steering Design

> Design document only. No code changes included.

---

## 1. Existing Engine & Queue Knobs

### 1.1 `NekoTasteEngine` (`app/src/main/kotlin/com/noescape/nekodeck/ml/NekoTasteEngine.kt`)
- **Stage 1 — Multi-signal labeling (`runTrainingPass`):**
  - `SKIP_THRESHOLD_MS = 30_000L` (plays `1..29_999ms` on tracks `>45s` increment `skipCounts[song.id]`).
  - `boostedIds` (`0.98f` target) / `dismissedIds` (`0.04f` target) persisted in `neko_taste_feedback` `SharedPreferences`.
  - Recency decay `exp(-daysAgo / 40.0)`.
- **Stage 2 — 24-dim L2-normalized embeddings (`fillFeatureVector`):**
  - `windowEmbeddings[ListeningWindow]` (Morning/Afternoon/Evening/Late Night).
  - `artistEmbeddings[artistId]` + Markov co-occurrence `artistTransitions[fromArtist][toArtist]` (20-min window).
  - Metadata/NLP token hashing in dims `14..19` (`title + albumName`).
  - Continuous features in dims `20..23`: `durNorm`, `eraNorm`, `explicitNorm`, `likedNorm`.
- **Stage 3 — Hybrid scoring (`scoreSongHybrid`):**
  - Momentum MLP (`24 -> 16 -> 1`, `MOMENTUM = 0.85f`) + Voyager `userCentroid` cosine similarity: `0.62f * mlpScore + 0.38f * cosine01`.
- **Stage 4 — Runtime ranking & discovery (`generateFlowQueue`, `fetchMultiSourceDiscovery`, `applyArtistDiversityRerank`):**
  - `TasteFlowMode` (`CURRENT_VIBE`, `REDISCOVERY`, `COMFORT`, `FOCUS`) biases candidate order and `modeBias`.
  - `ucbExplore` (`sqrt(2 * ln(totalPlays + 2) / (minArtistObs + 1)) * 0.045f`, capped at `0.11f`) controls exploration vs. exploitation.
  - `markovBoost` (`0.10f` max) controls artist transition continuity.
  - `skipPenalty` (`0.14f * skipCount`, capped at `0.32f`) and `recentPenalty` (`0.14f`).
  - `applyArtistDiversityRerank` applies `repeatCount * 0.085f` per primary artist.
  - `fetchMultiSourceDiscovery(seedSongIds, topArtistIds)` runs `YouTube.next`, `YouTube.related`, and `YouTube.artist` in parallel (5s timeout, 10-min cache).

### 1.2 Queue Refill (`app/src/main/kotlin/com/noescape/nekodeck/playback/MusicService.kt`)
- `withQueueEntry(recommended = true)` tags auto-added songs vs. manually queued songs (`recommended = false`).
- `upcomingRecommendationWindows(queuePlayer)` returns only upcoming auto-added windows after the current item.
- `onInfiniteQueueEnabled()` uses `recommendationQueue` (`YouTubeQueue(..., followAutomixPreview = true)`), `recommendationBuffer`, `infiniteQueueGeneration`, and `appendRecommendations(additions)`.

### 1.3 AI Integration (`app/src/main/kotlin/com/noescape/nekodeck/ai/AiTextService.kt`)
- `AiTextService.complete(config: AiServiceConfig, systemPrompt, userPrompt, temperature, maxTokens)` supports OpenAI, OpenRouter, Custom, and Gemini.
- `AiServiceConfig.canCallApi` gates availability; `AiIntegrationSettingsRepository` supplies the active config.

---

## 2. `SteerProfile` Data Model

**`SteerProfile` is a NEW data model** (does not currently exist in the codebase). It is transient and session-only (not persisted to `NekoTasteEngine`'s `SharedPreferences` or MLP weights):

```kotlin
data class SteerProfile(
    val id: String,
    val label: String,                     // Shown in pill, e.g. "More energy", "Only Punjabi"
    val source: SteerSource,               // CHIP or AI_TEXT
    val energyDelta: Float = 0f,           // -1.0 (chill) .. +1.0 (high energy)
    val noveltyBias: Float = 0f,           // -1.0 (familiar/favorites) .. +1.0 (surprise/UCB1)
    val markovWeightMultiplier: Float = 1f,// >1f = tighter artist flow; <1f = looser jumps
    val diversityPenalty: Float = 0.085f,  // Artist repeat penalty in applyArtistDiversityRerank
    val languageFilter: String? = null,    // e.g. "punjabi", "hindi", "english", or null
    val includeKeywords: List<String> = emptyList(),
    val excludeKeywords: List<String> = emptyList(),
    val searchQueryHint: String? = null,   // Optional YouTube.search seed when local/related pool is thin
    val maxTracksRemaining: Int = 12,      // Auto-expiry counter
    val sessionSkippedIds: Set<String> = emptySet(),
)
```

---

## 3. Chip → Engine Parameter Mapping

| Chip | `energyDelta` | `noveltyBias` | `markovWeightMultiplier` | `diversityPenalty` | `languageFilter` | Other |
|---|---|---|---|---|---|---|
| **More energy** | `+0.8f` | `+0.15f` | `0.8f` | `0.085f` | `null` | `includeKeywords = ["remix", "hype", "fast", "club", "gym", "bass", "phonk", "party"]`; prefer shorter/uptempo tracks (`duration in 120..240s`). |
| **Chill it down** | `-0.8f` | `-0.1f` | `1.3f` | `0.085f` | `null` | `includeKeywords = ["acoustic", "lofi", "chill", "ambient", "slowed", "piano", "unplugged", "sleep"]`; prefer longer tracks (`duration >= 200s`), penalize `explicit`. |
| **Only Punjabi / current language** | `0f` | `0f` | `1.1f` | `0.06f` | Detected from current song (script + title/artist tokens, defaulting to `"punjabi"` if ambiguous or user selects Punjabi) | Hard-boost matching language (`+0.35f`), strongly demote non-matching (`-0.40f`), add `searchQueryHint = "<lang> songs"` if discovery pool `< 8`. |
| **Surprise me** | `0f` | `+0.9f` | `0.4f` | `0.16f` | `null` | Boost `ucbExplore` (`* 2.5f`), set `recentPenalty = 0.30f`, prefer `song.id !in localIdSet` (`+0.22f`), suppress `mostPlayed` (`-0.15f`). |
| **Back to my favorites** | `0f` | `-0.85f` | `1.2f` | `0.07f` | `null` | Mirrors `TasteFlowMode.COMFORT`: boost `song.song.liked` (`+0.20f`), `mostPlayed` (`+0.18f`), `boostedIds` (`+0.18f`); zero out `ucbExplore`. |

All chips work **100% offline/without AI** via `NekoTasteEngine.generateSteeredQueue(profile, seedSong, limit)`.

---

## 4. Typed Text → AI → `SteerProfile`

- **AI privacy:** Send **only** the typed request + current track title/artist. **Never** send listening history, top artists, library contents, or account/auth data.

1. **Availability check:** Read `AiIntegrationSettingsRepository.configFlow.first()`. If `!config.canCallApi`:
   - Do **not** call `AiTextService`.
   - Run a lightweight local keyword parser (matches energy words, chill words, language names like `"punjabi"`, `"hindi"`, `"japanese"`, `"korean"`, `"spanish"`, `"english"`, `"favorites"`, `"new"`/`"discover"`), populating `SteerProfile(source = CHIP/LOCAL_PARSE)`. If nothing matches, show a brief inline message in the sheet ("Set up AI in Settings → AI Integration for custom prompts, or pick a chip").
2. **Prompt format:**
   - `systemPrompt`:
     ```text
     You translate a music listener's mood/queue request into a JSON steering profile.
     Return ONLY valid JSON with no markdown or explanation:
     {"label":"short 2-4 word pill label","energyDelta":0.0,"noveltyBias":0.0,"languageFilter":null,"includeKeywords":[],"excludeKeywords":[],"searchQueryHint":null}
     Rules:
     - energyDelta: -1.0 (very chill) to +1.0 (high energy)
     - noveltyBias: -1.0 (familiar favorites) to +1.0 (new discoveries)
     - languageFilter: lowercase language name (e.g. "punjabi") or null
     - includeKeywords / excludeKeywords: up to 6 lowercase mood/genre words
     - searchQueryHint: concise YouTube Music search query if a specific genre/language/era is requested, else null
     ```
   - `userPrompt`: `"Current track: \"${song.title}\" by ${artistNames}. Request: \"${userText}\""`
   - Parameters: `temperature = 0.1`, `maxTokens = 256`, wrapped in `withTimeoutOrNull(4_500L)`.
3. **Fallback on AI failure / timeout / invalid JSON:**
   - Catch `AiServiceException`, `JSONException`, or `null` timeout.
   - Fall back to the local keyword parser + `searchQueryHint = userText.trim()` so the user still gets an immediate, reasonable steer rather than a dead-end error.

---

## 5. Queue Refill & Replacement Rules

1. **Keep the current song playing uninterrupted.** Never call `player.stop()` or re-prepare the current `MediaItem`.
2. **Replace only upcoming auto-added songs:**
   - Use `MusicService.upcomingRecommendationWindows(queuePlayer)` (which filters windows after `currentMediaItemIndex` where `mediaItem.isRecommendedEntry == true`).
   - **Never** remove or reorder songs where `isRecommendedEntry == false` (songs the user queued manually via Play Next / Add to Queue, or tracks from an explicit album/playlist).
3. **Refill flow on Steer apply / clear:**
   - **Debounce steer changes by ~1s; only the last applies** (cancel any pending steer debounce/refill job before starting the latest one).
   - **Never stall playback:** If a steered refill isn't ready when the current song ends, immediately play the existing next item in the queue.
   - Cancel active `infiniteQueueJob` and increment `infiniteQueueGeneration`.
   - Remove only the upcoming `recommended == true` windows from `queuePlayer` (respecting `shuffleModeEnabled` traversal order).
   - Clear `recommendationBuffer`.
   - If a `SteerProfile` is active: generate ~15–20 steered tracks via `NekoTasteEngine.generateSteeredQueue(profile, currentSong, limit = 18)` (optionally blending `YouTube.search(profile.searchQueryHint)` when `searchQueryHint != null` or `languageFilter != null`) and append them with `.withQueueEntry(recommended = true)`.
   - When cleared: revert `activeSteer = null`, remove upcoming `recommended == true` windows, and call `onInfiniteQueueEnabled()` to refill from the normal Taste/YouTube radio stream.

---

## 6. Expiration Rules

A `SteerProfile` expires automatically (`activeSteer = null`, pill dismissed) when any of the following occur:
1. User taps `✕` on the steer pill (replaces upcoming auto-added songs with normal `onInfiniteQueueEnabled()`).
2. User starts a **new explicit queue/playlist/album** (`playQueue(...)` with a new non-steer source).
3. **Song counter reaches 0:** `maxTracksRemaining` (default `12`) decrements by `1` on each completed/transitioned auto-recommended track; when it hits `0`, `activeSteer` clears silently and subsequent refills revert to baseline Taste.
4. App process / `MusicService` terminates (session-only state; not persisted).

---

## 7. Skip Semantics Under Active Steer

- **Baseline behavior (`NekoTasteEngine`):** Early skips (`playTime < 30_000L` on tracks `> 45s`) are persisted in `PlaybackEvent` and penalized globally via `skipCounts[song.id]` (`0.14f` each) during `runTrainingPass()`.
- **Steer behavior (`activeSteer != null`):**
  - Skipping a track while steering **must not** call `recordFeedback(songId, positive = false)` or add to `dismissedIds`.
  - Add the skipped `mediaId` to `activeSteer.sessionSkippedIds` (excluded for the rest of the steer session) and record a `steerSkip` flag on the session/event so `NekoTasteEngine` ignores early-skip global penalties for tracks skipped during an active steer.
  - If the user skips **2+ steered tracks in a row**, shift `activeSteer` slightly (`markovWeightMultiplier *= 1.15f` or re-rank remaining buffer) without polluting global taste.

---

## 8. Energy, Mood & Language Data + Proxies

The local `SongEntity` / `MediaMetadata` schema does not store Spotify-style `energy`, `valence`, or `language` columns, and YouTube does not provide numeric audio features. **Do not invent fake numeric energy values.** Use these proxies instead:
1. **Language (`languageFilter`):**
   - **Script detection** on `title + album + artistNames`: Gurmukhi (`\u0A00..\u0A7F`) → `"punjabi"`, Devanagari (`\u0900..\u097F`) → `"hindi"`, Hangul → `"korean"`, Hiragana/Katakana/Kanji → `"japanese"`, Arabic → `"arabic"`, Cyrillic → `"russian"`, Latin → `"english"` (or `"latin"` fallback).
   - **Per-artist language learned from listening history:** Aggregate the dominant detected script/language per `artistId` across the user's listening events so Latin-script titles by a predominantly Punjabi/Hindi/Korean artist inherit that artist's learned language.
   - **Discovery fallback:** When `languageFilter != null` and local/related candidates have `< 6` matches, run `YouTube.search("${languageFilter} music", YouTube.SearchFilter.FILTER_SONG)` in `fetchSteerDiscovery` to seed the pool.
2. **Energy & Mood (`energyDelta`):**
   - **YouTube Music mood/genre playlists as discovery seeds:** For energy chips, seed `fetchMultiSourceDiscovery` / `YouTube.moodAndGenres()` / `YouTube.search` with YouTube Music mood/genre playlists (**Energize**, **Workout**, **Chill**, **Sleep**).
   - **Last.fm track/artist tags (when Last.fm is connected):** Query cached/fetched Last.fm tags (`energetic`, `dance`, `workout`, `rock`, `electronic` vs. `chill`, `ambient`, `acoustic`, `lofi`, `sleep`) to boost matching tracks.
   - **Metadata keyword cues & duration:** NLP keyword cues in `title + albumName` (`remix`, `club`, `gym`, `phonk`, `bass`, `fast`, `party` vs. `acoustic`, `lofi`, `chill`, `ambient`, `slowed`, `piano`, `sleep`) plus duration cues (shorter uptempo vs. longer `>= 200s` chill/focus).

---

## 9. UI Design (Existing Design Tokens)

- **Tokens (`Theme.kt` / `SonoraMotion.kt` / `SonoraSpacing`):**
  - Spacing: `SonoraSpacing.ExtraSmall` (4dp), `Small` (8dp), `Medium` (12dp), `Large` (16dp), `ExtraLarge` (24dp).
  - Corners (`NekoDeckContinuousShape`): `16.dp` chips, `22.dp` / `28.dp` sheet, `50%` pill.
  - Motion: `colorOsOpenSpring()` for sheet/pill appear & dismiss (`snap()` when `LocalAnimationsDisabled.current`).
- **Button placement in V8 (`PlayerComponents.kt`):**
  - In `V8PortraitContent` / `V8LandscapeContent`, add a compact **"Steer"** `IconButton` / pill icon (`R.drawable.discover_tune`, `48.dp` touch target) in the V8 bottom utility row (or alongside `V8MetadataActions` / bottom bar actions in `Player.kt`), highlighted with `MaterialTheme.colorScheme.primary` when `activeSteer != null`.
- **Active Steer Pill (under artist in `V8MetadataActions`):**
  - Shown via `AnimatedVisibility` directly below `ClickableArtists` when `activeSteer != null`.
  - `NekoDeckContinuousShape(percent = 50)`, `foreground.copy(alpha = 0.12f)` fill, `12.sp` Medium text (`"Steer: ${steer.label}"`), plus an `✕` icon button (`24.dp` visual, `48.dp` touch target via `minimumInteractiveComponentSize` or padded `Box`) to clear.
- **Steer Modal Bottom Sheet (`SteerSheet.kt`):**
  - `ModalBottomSheet` with `NekoDeckContinuousShape(28.dp)` top corners.
  - Title: `"Steer your queue"` (`20.sp` Bold), subtitle: `"Bends upcoming auto-added tracks"` (`13.sp`, 64% alpha).
  - `FlowRow` (`8.dp` spacing) of the 5 preset `FilterChip`s (`NekoDeckContinuousShape(16.dp)`), `48.dp` min height.
  - `OutlinedTextField` (`NekoDeckContinuousShape(16.dp)`) for custom prompt (e.g., `"90s rainy night drive"`), with an inline `"Apply"` `FilledTonalButton` (`LoadingIndicator` while AI resolves).

---

## 10. Implementation Order (4 Small Tasks)

1. **Task 1 — Core `SteerProfile` + `NekoTasteEngine` steering:**
   - Add `SteerProfile`, `SteerSource`, `SteerChipPreset` + language/energy proxy scorer + `generateSteeredQueue(...)` in `ml/NekoTasteEngine.kt`.
2. **Task 2 — AI prompt translator + local fallback:**
   - Add `ai/AiSteerTranslator.kt` using `AiTextService.complete(...)`, JSON parser, 4.5s timeout, and offline keyword fallback.
3. **Task 3 — `MusicService` + `PlayerConnection` session state & queue refill:**
   - Add `activeSteer: StateFlow<SteerProfile?>`, `applySteer(...)`, `clearSteer()`, upcoming `recommended`-only replacement, auto-expiry counter, and steer-aware skip handling in `playback/MusicService.kt` and `playback/PlayerConnection.kt`.
4. **Task 4 — V8 UI (`Steer` button, pill under artist, `SteerSheet`):**
   - Add `ui/player/SteerSheet.kt` and wire the button + active pill in `ui/player/PlayerComponents.kt` and `ui/player/Player.kt`.

---

## 11. Risks to Existing Recommendations & Mitigations

1. **Polluting long-term `NekoTasteEngine` weights with temporary mood skips:**
   - *Mitigation:* Never mutate `boostedIds`, `dismissedIds`, `userCentroid`, or MLP weights (`w1`/`w2`) during a steer; keep `sessionSkippedIds` strictly inside `SteerProfile`.
2. **Wiping out songs the user manually queued:**
   - *Mitigation:* Filter strictly with `upcomingRecommendationWindows(queuePlayer)` (`isRecommendedEntry == true`); never touch `recommended == false` windows.
3. **Language filter starving the queue on small local libraries:**
   - *Mitigation:* If `< 6` candidates pass `languageFilter`, fall back to `YouTube.search` for that language, and if still sparse, soft-demote (`-0.40f`) rather than hard-dropping all tracks so playback never stalls.
4. **Slow or unconfigured AI blocking the UI:**
   - *Mitigation:* Check `AiServiceConfig.canCallApi` upfront, enforce a `4.5s` timeout, and fall back to local keyword parsing + `searchQueryHint`.
