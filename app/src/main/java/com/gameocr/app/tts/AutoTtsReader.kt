package com.gameocr.app.tts

import com.gameocr.app.data.Settings
import com.gameocr.app.data.TtsReadTarget
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * Automatic screen-translation reading shared by every translation mode: manual capture,
 * region/full-screen, adaptive text, floating window, word select, input translation and loop.
 *
 * Reads one bubble at a time in the order supplied (top to bottom), waits for the speech to end,
 * then waits the configured delay before the next bubble. In loop mode the same detected text is
 * never read twice until the OCR text changes.
 */
@Singleton
class AutoTtsReader @Inject constructor(
    private val ttsEngine: TtsEngine,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var lastLoopSignature: String? = null
    @Volatile private var generation: Long = 0L

    /**
     * @param items source-to-translation pairs already ordered from top to bottom.
     * @param loopMode true for automatic/continuous loop capture; identical OCR text is skipped.
     */
    fun speakBlocks(
        items: List<Pair<String, String>>,
        settings: Settings,
        loopMode: Boolean,
    ) {
        runCatching {
            if (!settings.ttsEnabled) return
            val readSource = settings.ttsReadTarget == TtsReadTarget.SOURCE
            val texts = items.mapNotNull { (source, translation) ->
                val raw = if (readSource) source else translation
                filterTtsBlockedWords(raw, settings.ttsBlockedWords).takeIf { it.isNotBlank() }
            }
            if (texts.isEmpty()) return
            val signature = ttsTextSignature(texts)
            if (loopMode && signature == lastLoopSignature) return
            if (loopMode) lastLoopSignature = signature
            val requestGeneration = ++generation
            job?.cancel()
            job = scope.launch {
                texts.forEachIndexed { index, text ->
                    if (!isActive || generation != requestGeneration) return@launch
                    val playbackId = "auto-tts-$requestGeneration-$index"
                    try {
                        if (readSource) {
                            ttsEngine.speakSource(text, settings, playbackId)
                        } else {
                            ttsEngine.speak(text, settings, playbackId)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Throwable) {
                        Timber.w(error, "Automatic TTS failed")
                    }
                    awaitPlaybackIdle()
                    if (index < texts.lastIndex && settings.ttsBubbleDelayMs > 0) {
                        delay(settings.ttsBubbleDelayMs.toLong())
                    }
                }
            }
        }.onFailure { Timber.w(it, "Automatic TTS request failed") }
    }

    fun resetLoopDedup() {
        lastLoopSignature = null
    }

    fun stop() {
        generation++
        job?.cancel()
        job = null
        runCatching { ttsEngine.stop() }
    }

    private suspend fun awaitPlaybackIdle() {
        runCatching {
            withTimeoutOrNull(MAX_UTTERANCE_WAIT_MS) {
                ttsEngine.playbackState.first { it.phase == TtsPlaybackPhase.IDLE }
            }
        }
    }

    companion object {
        private const val MAX_UTTERANCE_WAIT_MS = 120_000L
    }
}
