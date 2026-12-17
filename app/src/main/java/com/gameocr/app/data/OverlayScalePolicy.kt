package com.gameocr.app.data

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** What the automatic screen translator reads aloud when TTS is enabled. */
@Serializable
enum class TtsReadTarget {
    /** Read the translated text. */
    TRANSLATION,
    /** Read the OCR source text. */
    SOURCE,
}

const val MIN_OVERLAY_SCALE = 1
const val MAX_OVERLAY_SCALE = 100
const val DEFAULT_OVERLAY_BOX_SCALE = 50
/** Maps to 14sp with [overlayTranslationFontSizeSp]. */
const val DEFAULT_OVERLAY_FONT_SCALE = 31
const val MIN_OVERLAY_FONT_SIZE_SP = 4
const val MAX_OVERLAY_FONT_SIZE_SP = 36
const val MAX_TTS_BUBBLE_DELAY_MS = 10_000

fun normalizedOverlayScale(value: Int): Int =
    value.coerceIn(MIN_OVERLAY_SCALE, MAX_OVERLAY_SCALE)

/** 1 -> 4sp, 100 -> 36sp, linear between. */
fun overlayTranslationFontSizeSp(scale: Int): Int {
    val normalized = normalizedOverlayScale(scale)
    val span = (MAX_OVERLAY_FONT_SIZE_SP - MIN_OVERLAY_FONT_SIZE_SP).toFloat()
    return (MIN_OVERLAY_FONT_SIZE_SP + (normalized - 1) * span / (MAX_OVERLAY_SCALE - 1))
        .roundToInt()
        .coerceIn(MIN_OVERLAY_FONT_SIZE_SP, MAX_OVERLAY_FONT_SIZE_SP)
}

/** Horizontal inner padding of a translation bubble, in dp. 1 -> 0dp, 100 -> 16dp. */
fun overlayBoxPaddingDp(scale: Int): Int {
    val normalized = normalizedOverlayScale(scale)
    return ((normalized - 1) * 16f / (MAX_OVERLAY_SCALE - 1)).roundToInt()
}

/** Minimum width of a translation bubble, in dp. 1 -> 0dp, 100 -> 320dp. */
fun overlayBoxMinWidthDp(scale: Int): Int {
    val normalized = normalizedOverlayScale(scale)
    return ((normalized - 1) * 320f / (MAX_OVERLAY_SCALE - 1)).roundToInt()
}

/** Minimum height of a translation bubble, in dp. 1 -> 0dp, 100 -> 240dp. */
fun overlayBoxMinHeightDp(scale: Int): Int {
    val normalized = normalizedOverlayScale(scale)
    return ((normalized - 1) * 240f / (MAX_OVERLAY_SCALE - 1)).roundToInt()
}

fun normalizedTtsBubbleDelayMs(value: Int): Int =
    value.coerceIn(0, MAX_TTS_BUBBLE_DELAY_MS)
