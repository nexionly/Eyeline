package com.example.capture

/**
 * Pure, deterministic state machine for voice-activated teleprompter scrolling.
 *
 * Uses an adaptive ambient noise floor, sensitivity-scaled hysteresis thresholds, a breath
 * hangover window (so natural pauses between words never cause stutter), and smooth
 * ramp-in / ramp-out multipliers (0f..1f) to drive silky 60fps scroll velocity.
 */
class VoicePacingEngine(
    private val breathHangoverMs: Long = DEFAULT_BREATH_HANGOVER_MS,
    private val rampUpMs: Long = DEFAULT_RAMP_UP_MS,
    private val rampDownMs: Long = DEFAULT_RAMP_DOWN_MS,
) {
    data class PacingSnapshot(
        /** Smooth scroll speed multiplier in [0f, 1f]. */
        val scrollMultiplier: Float,
        /** True while active speech or natural breath hangover is keeping scroll awake. */
        val isVoiceActive: Boolean,
        /** True once speech has been detected at least once in the current take. */
        val hasHeardSpeech: Boolean,
    )

    private var noiseFloor: Float = INITIAL_NOISE_FLOOR
    private var isSpeakingGateOpen: Boolean = false
    private var hasHeardSpeech: Boolean = false
    private var lastSpeechTimestampMs: Long = 0L
    private var lastUpdateTimestampMs: Long = 0L
    private var currentMultiplier: Float = 0f

    fun reset() {
        noiseFloor = INITIAL_NOISE_FLOOR
        isSpeakingGateOpen = false
        hasHeardSpeech = false
        lastSpeechTimestampMs = 0L
        lastUpdateTimestampMs = 0L
        currentMultiplier = 0f
    }

    /**
     * Advances the voice gate using the current normalized studio audio level (`0f..1f`),
     * user sensitivity (`0f..1f`, where higher = triggers on softer speech), and monotonic clock.
     */
    fun update(
        audioLevel: Float,
        sensitivity: Float,
        nowMs: Long,
        isMicStreamActive: Boolean = true,
    ): PacingSnapshot {
        val clampedLevel = audioLevel.coerceIn(0f, 1f)
        val clampedSens = sensitivity.coerceIn(0f, 1f)

        val dtMs = if (lastUpdateTimestampMs == 0L) {
            0L
        } else {
            (nowMs - lastUpdateTimestampMs).coerceIn(0L, 250L)
        }
        lastUpdateTimestampMs = nowMs

        // If mic hardware stream is unavailable (e.g. muted emulator), never stall the creator
        if (!isMicStreamActive) {
            currentMultiplier = 1f
            return PacingSnapshot(
                scrollMultiplier = 1f,
                isVoiceActive = true,
                hasHeardSpeech = hasHeardSpeech,
            )
        }

        // Higher sensitivity lowers the margin required above the ambient noise floor.
        val startMargin = 0.24f - clampedSens * 0.14f // 0.24 (Low) .. 0.17 (Balanced) .. 0.10 (High)
        val sustainMargin = startMargin * 0.62f

        val startThreshold = (noiseFloor + startMargin).coerceIn(0.14f, 0.62f)
        val sustainThreshold = (noiseFloor + sustainMargin).coerceIn(0.10f, startThreshold - 0.03f)

        if (!isSpeakingGateOpen) {
            if (clampedLevel >= startThreshold) {
                isSpeakingGateOpen = true
                hasHeardSpeech = true
                lastSpeechTimestampMs = nowMs
            } else {
                // Adapt ambient noise floor slowly downward or gently upward while quiet
                val alpha = if (clampedLevel < noiseFloor) 0.08f else 0.025f
                noiseFloor = (noiseFloor * (1f - alpha) + clampedLevel * alpha)
                    .coerceIn(0.03f, MAX_NOISE_FLOOR)
            }
        } else {
            if (clampedLevel >= sustainThreshold) {
                lastSpeechTimestampMs = nowMs
            } else if (nowMs - lastSpeechTimestampMs >= breathHangoverMs) {
                isSpeakingGateOpen = false
            }
        }

        val target = if (isSpeakingGateOpen) 1f else 0f
        if (dtMs > 0L) {
            if (target > currentMultiplier) {
                val step = dtMs.toFloat() / rampUpMs.toFloat()
                currentMultiplier = (currentMultiplier + step).coerceAtMost(1f)
            } else if (target < currentMultiplier) {
                val step = dtMs.toFloat() / rampDownMs.toFloat()
                currentMultiplier = (currentMultiplier - step).coerceAtLeast(0f)
            }
        } else if (isSpeakingGateOpen) {
            currentMultiplier = 1f
        }

        return PacingSnapshot(
            scrollMultiplier = currentMultiplier,
            isVoiceActive = isSpeakingGateOpen,
            hasHeardSpeech = hasHeardSpeech,
        )
    }

    companion object {
        const val DEFAULT_BREATH_HANGOVER_MS = 650L
        const val DEFAULT_RAMP_UP_MS = 140L
        const val DEFAULT_RAMP_DOWN_MS = 280L
        private const val INITIAL_NOISE_FLOOR = 0.10f
        private const val MAX_NOISE_FLOOR = 0.34f
    }
}
