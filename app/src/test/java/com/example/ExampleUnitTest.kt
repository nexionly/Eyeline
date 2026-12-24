package com.example

import com.example.capture.HardwareShutterBus
import com.example.data.model.ScriptMetricsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `word count and reading time calculate accurately`() {
        val sample = (1..135).joinToString(" ") { "word" }
        val metrics = ScriptMetricsCalculator.calculate(sample, scrollSpeedLevel = 3.0f)
        assertEquals(135, metrics.wordCount)
        assertTrue(metrics.estimatedSeconds in 55..65)
        assertEquals("01:05", ScriptMetricsCalculator.formatTimer(65L))
    }

    @Test
    fun `empty script produces zero words and zero seconds`() {
        val metrics = ScriptMetricsCalculator.calculate("   \n  ")
        assertEquals(0, metrics.wordCount)
        assertEquals(0, metrics.estimatedSeconds)
        assertEquals("0s", metrics.formattedDuration())
    }

    @Test
    fun `volume down shutter bus only intercepts when active and enabled`() {
        HardwareShutterBus.isStudioCaptureActive = false
        HardwareShutterBus.isVolumeDownShutterEnabled = true
        assertFalse(HardwareShutterBus.shouldInterceptVolumeDown())

        HardwareShutterBus.isStudioCaptureActive = true
        HardwareShutterBus.isVolumeDownShutterEnabled = false
        assertFalse(HardwareShutterBus.shouldInterceptVolumeDown())

        HardwareShutterBus.isStudioCaptureActive = true
        HardwareShutterBus.isVolumeDownShutterEnabled = true
        assertTrue(HardwareShutterBus.shouldInterceptVolumeDown())

        HardwareShutterBus.isStudioCaptureActive = false
    }

    @Test
    fun `video gallery export metadata embeds script title and formatted date`() {
        val metadata = com.example.capture.VideoGalleryExporter.buildExportMetadata(
            scriptTitle = "Morning Hook #1!",
            recordedAtMillis = 1_795_369_200_000L,
            locale = java.util.Locale.US,
        )
        assertEquals("Morning Hook #1!", metadata.title)
        assertTrue(metadata.displayName.startsWith("Morning_Hook_1_"))
        assertTrue(metadata.displayName.endsWith(".mp4"))
        assertTrue(metadata.description.contains("Script: Morning Hook #1!"))
        assertTrue(metadata.description.contains("Recorded"))
        assertEquals(1_795_369_200_000L, metadata.recordedAtMillis)
    }

    @Test
    fun `timeline edit splits, cuts middle segment, skips during playback, and merges ranges`() {
        var state = com.example.capture.TimelineEditState.initial(10_000L)
        assertFalse(state.hasRemovals)
        assertEquals(10_000L, state.keptDurationMs)
        // Cannot cut the single remaining clip
        assertFalse(state.canToggleCut(state.selectedSegmentId))

        // Split at 3s and 6s, then cut the middle [3s..6s] section
        state = state.splitAt(3_000L)
        state = state.splitAt(6_000L)
        state = state.selectSegmentAt(4_500L)
        assertTrue(state.canToggleCut(state.selectedSegmentId))
        state = state.toggleCut(state.selectedSegmentId)

        assertEquals(1, state.cutCount)
        assertEquals(7_000L, state.keptDurationMs)
        assertEquals(listOf(0L..3_000L, 6_000L..10_000L), state.mergedKeptRanges())

        // Live playback coordinator skips cleanly over [3s..6s] and loops at end
        assertEquals(null, state.nextPlaybackPosition(1_500L))
        assertEquals(6_000L, state.nextPlaybackPosition(3_100L))
        assertEquals(0L, state.nextPlaybackPosition(9_990L))

        // Undo restores the cut middle section; uncut split merges into a single continuous export range
        state = state.undo()
        assertFalse(state.hasRemovals)
        assertEquals(listOf(0L..10_000L), state.mergedKeptRanges())
    }

    @Test
    fun `timeline outer trim handles preserve middle cuts and support pulling handles back`() {
        var state = com.example.capture.TimelineEditState.initial(10_000L)
            .splitAt(4_000L)
            .splitAt(6_000L)
            .selectSegmentAt(5_000L)
        state = state.toggleCut(state.selectedSegmentId)

        // Trim leading to 1.5s and trailing to 8.5s
        state = state.recordUndoCheckpoint().trimLeadingTo(1_500L).trimTrailingTo(8_500L)
        assertEquals(1_500L, state.trimStartMs)
        assertEquals(8_500L, state.trimEndMs)
        assertEquals(listOf(1_500L..4_000L, 6_000L..8_500L), state.mergedKeptRanges())

        // Pulling left handle back to 500ms uncovers kept footage while keeping middle cut intact
        state = state.trimLeadingTo(500L)
        assertEquals(500L, state.trimStartMs)
        assertEquals(listOf(500L..4_000L, 6_000L..8_500L), state.mergedKeptRanges())

        // Reset restores full unedited clip
        state = state.reset()
        assertFalse(state.hasEdits)
        assertEquals(10_000L, state.keptDurationMs)
    }

    @Test
    fun `video share helper derives expected FileProvider authority`() {
        assertEquals(
            "com.aistudio.eyeline.vkqrmp.fileprovider",
            com.example.capture.VideoShareHelper.authorityFor("com.aistudio.eyeline.vkqrmp"),
        )
    }

    @Test
    fun `studio orientation helper detects portrait vs landscape with hysteresis`() {
        // Clearly upright / upside-down angles resolve to portrait
        assertTrue(com.example.ui.components.StudioOrientationHelper.resolvePhysicallyPortrait(0, false))
        assertTrue(com.example.ui.components.StudioOrientationHelper.resolvePhysicallyPortrait(350, false))
        assertTrue(com.example.ui.components.StudioOrientationHelper.resolvePhysicallyPortrait(180, false))

        // Clearly left- or right-landscape angles resolve to horizontal (not portrait)
        assertFalse(com.example.ui.components.StudioOrientationHelper.resolvePhysicallyPortrait(90, true))
        assertFalse(com.example.ui.components.StudioOrientationHelper.resolvePhysicallyPortrait(270, true))

        // Diagonal dead-zone preserves current state to avoid flicker
        assertTrue(com.example.ui.components.StudioOrientationHelper.resolvePhysicallyPortrait(45, true))
        assertFalse(com.example.ui.components.StudioOrientationHelper.resolvePhysicallyPortrait(45, false))

        // Flat / unknown orientation never blocks landscape recording
        assertFalse(
            com.example.ui.components.StudioOrientationHelper.resolvePhysicallyPortrait(
                com.example.ui.components.StudioOrientationHelper.ORIENTATION_UNKNOWN,
                true,
            )
        )
    }

    @Test
    fun `camera encoder profile support detects standard profiles across API levels`() {
        // Modern API (31+) with standard 1080p profile
        assertTrue(
            com.example.capture.CameraEncoderProfileSupport.evaluateProfileAvailability(
                cameraId = "1",
                sdkInt = 36,
                hasModernProfile = { id, quality ->
                    id == "1" && quality == android.media.CamcorderProfile.QUALITY_1080P
                },
                hasLegacyProfile = { _, _ -> false },
            )
        )

        // Emulator / virtual camera with zero standard profiles returns false cleanly
        assertFalse(
            com.example.capture.CameraEncoderProfileSupport.evaluateProfileAvailability(
                cameraId = "0",
                sdkInt = 36,
                hasModernProfile = { _, _ -> false },
                hasLegacyProfile = { _, _ -> true },
            )
        )

        // Legacy API (< 31) with numeric cameraId and 720p profile
        assertTrue(
            com.example.capture.CameraEncoderProfileSupport.evaluateProfileAvailability(
                cameraId = "0",
                sdkInt = 30,
                hasModernProfile = { _, _ -> false },
                hasLegacyProfile = { id, quality ->
                    id == 0 && quality == android.media.CamcorderProfile.QUALITY_720P
                },
            )
        )

        // Blank or non-numeric legacy cameraId returns false safely
        assertFalse(
            com.example.capture.CameraEncoderProfileSupport.evaluateProfileAvailability(
                cameraId = "external_uvc",
                sdkInt = 30,
                hasModernProfile = { _, _ -> true },
                hasLegacyProfile = { _, _ -> true },
            )
        )
    }

    @Test
    fun `voice pacing engine gates scroll on speech, holds across breaths, and falls back if mic inactive`() {
        val engine = com.example.capture.VoicePacingEngine(
            breathHangoverMs = 650L,
            rampUpMs = 140L,
            rampDownMs = 280L,
        )

        // Quiet ambient noise stays paused
        var snap = engine.update(audioLevel = 0.08f, sensitivity = 0.5f, nowMs = 1_000L, isMicStreamActive = true)
        assertFalse(snap.isVoiceActive)
        assertEquals(0f, snap.scrollMultiplier, 0.001f)

        // Speaking opens gate and ramps up to 1.0 smoothly
        snap = engine.update(audioLevel = 0.55f, sensitivity = 0.5f, nowMs = 1_070L, isMicStreamActive = true)
        assertTrue(snap.isVoiceActive)
        assertTrue(snap.hasHeardSpeech)
        assertTrue(snap.scrollMultiplier > 0.4f)

        snap = engine.update(audioLevel = 0.50f, sensitivity = 0.5f, nowMs = 1_220L, isMicStreamActive = true)
        assertEquals(1f, snap.scrollMultiplier, 0.001f)

        // Brief 400ms breath stays awake during 650ms hangover window
        snap = engine.update(audioLevel = 0.06f, sensitivity = 0.5f, nowMs = 1_620L, isMicStreamActive = true)
        assertTrue(snap.isVoiceActive)
        assertEquals(1f, snap.scrollMultiplier, 0.001f)

        // Sustained silence past hangover closes gate and ramps smoothly back down to 0
        snap = engine.update(audioLevel = 0.06f, sensitivity = 0.5f, nowMs = 1_900L, isMicStreamActive = true)
        assertFalse(snap.isVoiceActive)
        snap = engine.update(audioLevel = 0.06f, sensitivity = 0.5f, nowMs = 2_100L, isMicStreamActive = true)
        snap = engine.update(audioLevel = 0.06f, sensitivity = 0.5f, nowMs = 2_300L, isMicStreamActive = true)
        assertEquals(0f, snap.scrollMultiplier, 0.001f)

        // Inactive mic hardware stream never stalls teleprompter
        val fallbackSnap = engine.update(audioLevel = 0f, sensitivity = 0.5f, nowMs = 2_400L, isMicStreamActive = false)
        assertTrue(fallbackSnap.isVoiceActive)
        assertEquals(1f, fallbackSnap.scrollMultiplier, 0.001f)
    }

    @Test
    fun `silence trim analyzer detects leading middle and trailing dead air and ignores flat clips`() {
        // 100 bars across 10,000ms (100ms/bar):
        // 0..9 (1.0s) leading silence, 10..39 speech, 40..54 (1.5s) middle pause, 55..84 speech, 85..99 (1.5s) trailing silence
        val bars = (0 until 100).map { i ->
            when {
                i in 0..9 -> 0.06f
                i in 40..54 -> 0.06f
                i in 85..99 -> 0.06f
                else -> 0.68f
            }
        }

        val analysis = com.example.capture.SilenceTrimAnalyzer.analyze(bars, durationMs = 10_000L)
        assertTrue(analysis.hasSuggestions)
        assertEquals(3, analysis.regions.size)
        assertEquals(com.example.capture.SilenceKind.LEADING, analysis.regions[0].kind)
        assertEquals(com.example.capture.SilenceKind.MIDDLE, analysis.regions[1].kind)
        assertEquals(com.example.capture.SilenceKind.TRAILING, analysis.regions[2].kind)
        // Natural breath padding keeps boundaries safely inside silence
        assertTrue(analysis.regions[0].endMs < 1_000L)
        assertTrue(analysis.regions[1].startMs > 4_000L && analysis.regions[1].endMs < 5_500L)
        assertTrue(analysis.regions[2].startMs > 8_500L)

        // Applying auto-silence cuts marks AI_SILENCE_GAP segments, clears remaining suggestions, and supports single Undo
        val initial = com.example.capture.TimelineEditState.initial(10_000L)
        val trimmed = initial.applyAutoSilenceCuts(analysis.ranges)
        assertEquals(3, trimmed.cutCount)
        assertTrue(trimmed.removedSegments.all { it.origin == com.example.capture.CutOrigin.AI_SILENCE_GAP })
        assertFalse(com.example.capture.SilenceTrimAnalyzer.remainingSuggestions(analysis, trimmed).hasSuggestions)

        val undone = trimmed.undo()
        assertFalse(undone.hasRemovals)
        assertEquals(10_000L, undone.keptDurationMs)

        // Flat / all-silent waveform never proposes destructive cuts
        val flatQuiet = List(96) { 0.06f }
        assertFalse(com.example.capture.SilenceTrimAnalyzer.analyze(flatQuiet, durationMs = 10_000L).hasSuggestions)
    }
}
