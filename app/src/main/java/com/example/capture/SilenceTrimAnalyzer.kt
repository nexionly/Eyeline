package com.example.capture

import kotlin.math.roundToLong

enum class SilenceKind {
    LEADING,
    MIDDLE,
    TRAILING,
}

data class SilenceRegion(
    val startMs: Long,
    val endMs: Long,
    val kind: SilenceKind,
) {
    val durationMs: Long
        get() = (endMs - startMs).coerceAtLeast(0L)

    fun toRange(): LongRange = startMs..endMs
}

data class SilenceAnalysis(
    val regions: List<SilenceRegion>,
) {
    val hasSuggestions: Boolean
        get() = regions.isNotEmpty()

    val totalRemovableMs: Long
        get() = regions.sumOf { it.durationMs }

    val ranges: List<LongRange>
        get() = regions.map { it.toRange() }

    companion object {
        val Empty = SilenceAnalysis(emptyList())
    }
}

/**
 * Pure, deterministic audio-waveform silence detector for Eyeline's Trim & Cut Editor.
 *
 * Inspects normalized perceptual RMS bars from [AudioWaveformExtractor] to identify dead air
 * at the start/end of a take and awkward mid-take pauses, while leaving natural breath padding
 * around speech edges so auto-trimmed cuts sound crisp and conversational.
 */
object SilenceTrimAnalyzer {

    private const val MIN_LEADING_SILENCE_MS = 350L
    private const val MIN_TRAILING_SILENCE_MS = 350L
    private const val MIN_MIDDLE_SILENCE_MS = 750L

    private const val LEADING_SPEECH_PAD_MS = 120L
    private const val TRAILING_SPEECH_PAD_MS = 140L
    private const val MIDDLE_SPEECH_PAD_MS = 140L

    private const val MIN_EFFECTIVE_CUT_MS = 220L

    fun analyze(
        amplitudes: List<Float>,
        durationMs: Long,
    ): SilenceAnalysis {
        if (amplitudes.isEmpty() || durationMs < 1_000L) {
            return SilenceAnalysis.Empty
        }

        val sorted = amplitudes.sorted()
        val maxAmp = sorted.last()
        val minAmp = sorted.first()

        // Guard: if the clip has no clear speech dynamics (e.g. completely muted or constant tone),
        // do not propose destructive auto-cuts.
        if (maxAmp < 0.28f || (maxAmp - minAmp) < 0.16f) {
            return SilenceAnalysis.Empty
        }

        // Adaptive threshold anchored to quiet percentile, bounded for perceptual RMS bars
        val p20 = sorted[(sorted.size * 0.20f).toInt().coerceIn(0, sorted.lastIndex)]
        val silenceThreshold = (p20 + 0.08f).coerceIn(0.15f, 0.25f)

        // Ensure there is genuine audible speech above threshold
        val audibleCount = amplitudes.count { it > silenceThreshold }
        if (audibleCount == 0) {
            return SilenceAnalysis.Empty
        }

        val barCount = amplitudes.size
        val msPerBar = durationMs.toDouble() / barCount.toDouble()

        val rawRuns = mutableListOf<Pair<Int, Int>>() // inclusive startIdx..endIdx
        var runStart = -1
        for (i in 0 until barCount) {
            val isQuiet = amplitudes[i] <= silenceThreshold
            if (isQuiet && runStart < 0) {
                runStart = i
            } else if (!isQuiet && runStart >= 0) {
                rawRuns += runStart to (i - 1)
                runStart = -1
            }
        }
        if (runStart >= 0) {
            rawRuns += runStart to (barCount - 1)
        }

        val regions = mutableListOf<SilenceRegion>()
        for ((startIdx, endIdx) in rawRuns) {
            val rawStartMs = (startIdx * msPerBar).roundToLong().coerceIn(0L, durationMs)
            val rawEndMs = ((endIdx + 1) * msPerBar).roundToLong().coerceIn(0L, durationMs)
            val rawDurationMs = rawEndMs - rawStartMs

            val isLeading = startIdx == 0
            val isTrailing = endIdx == barCount - 1

            when {
                isLeading && isTrailing -> continue // Entire clip quiet; never cut everything
                isLeading -> {
                    if (rawDurationMs >= MIN_LEADING_SILENCE_MS) {
                        val trimmedEnd = (rawEndMs - LEADING_SPEECH_PAD_MS).coerceAtLeast(0L)
                        if (trimmedEnd >= MIN_EFFECTIVE_CUT_MS) {
                            regions += SilenceRegion(
                                startMs = 0L,
                                endMs = trimmedEnd,
                                kind = SilenceKind.LEADING,
                            )
                        }
                    }
                }
                isTrailing -> {
                    if (rawDurationMs >= MIN_TRAILING_SILENCE_MS) {
                        val trimmedStart = (rawStartMs + TRAILING_SPEECH_PAD_MS).coerceAtMost(durationMs)
                        if (durationMs - trimmedStart >= MIN_EFFECTIVE_CUT_MS) {
                            regions += SilenceRegion(
                                startMs = trimmedStart,
                                endMs = durationMs,
                                kind = SilenceKind.TRAILING,
                            )
                        }
                    }
                }
                else -> {
                    if (rawDurationMs >= MIN_MIDDLE_SILENCE_MS) {
                        val cutStart = (rawStartMs + MIDDLE_SPEECH_PAD_MS).coerceAtMost(durationMs)
                        val cutEnd = (rawEndMs - MIDDLE_SPEECH_PAD_MS).coerceAtLeast(cutStart)
                        if (cutEnd - cutStart >= MIN_EFFECTIVE_CUT_MS) {
                            regions += SilenceRegion(
                                startMs = cutStart,
                                endMs = cutEnd,
                                kind = SilenceKind.MIDDLE,
                            )
                        }
                    }
                }
            }
        }

        if (regions.isEmpty()) return SilenceAnalysis.Empty

        // Final safety guardrail: never trim away so much that kept footage falls below minimum
        val totalCut = regions.sumOf { it.durationMs }
        val remainingMs = durationMs - totalCut
        if (remainingMs < TimelineEditState.MIN_KEPT_DURATION_MS) {
            return SilenceAnalysis.Empty
        }

        return SilenceAnalysis(regions)
    }

    /**
     * Filters [analysis] down to silence regions that are not already covered by existing cuts
     * in [editState], so the UI only offers "Trim Silence" when actionable dead air remains.
     */
    fun remainingSuggestions(
        analysis: SilenceAnalysis,
        editState: TimelineEditState,
    ): SilenceAnalysis {
        if (!analysis.hasSuggestions) return SilenceAnalysis.Empty
        val kept = editState.keptSegments
        if (kept.isEmpty()) return SilenceAnalysis.Empty

        val actionable = analysis.regions.filter { region ->
            // Compute how much of this silence region is still inside kept footage
            var uncoveredMs = 0L
            for (seg in kept) {
                val overlapStart = maxOf(region.startMs, seg.startMs)
                val overlapEnd = minOf(region.endMs, seg.endMs)
                if (overlapEnd > overlapStart) {
                    uncoveredMs += (overlapEnd - overlapStart)
                }
            }
            uncoveredMs >= MIN_EFFECTIVE_CUT_MS
        }
        return SilenceAnalysis(actionable)
    }
}
