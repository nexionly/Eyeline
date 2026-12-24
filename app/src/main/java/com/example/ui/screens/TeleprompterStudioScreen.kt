package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.net.Uri
import android.provider.Settings
import android.view.OrientationEventListener
import android.view.Surface
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.AudioStats
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WbIncandescent
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.capture.CameraEncoderProfileSupport
import com.example.capture.FallbackSurfaceRecorder
import com.example.capture.HardwareShutterBus
import com.example.data.model.ScriptMetricsCalculator
import com.example.data.preferences.RecordingAspectMode
import com.example.ui.components.AspectModeTogglePill
import com.example.ui.components.CountdownOverlay
import com.example.ui.components.FramingGridOverlay
import com.example.ui.components.LandscapeRotatePromptBanner
import com.example.ui.components.LiveAudioLevelMeter
import com.example.ui.components.QuickAdjustDrawer
import com.example.ui.components.ScreenRimLightOverlay
import com.example.ui.components.StudioOrientationHelper
import com.example.ui.components.TeleprompterOverlay
import com.example.ui.theme.DarkCharcoalBg
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.TallyCrimson
import com.example.ui.viewmodel.StudioCaptureCommand
import com.example.ui.viewmodel.StudioPhase
import com.example.ui.viewmodel.StudioViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun TeleprompterStudioScreen(
    viewModel: StudioViewModel,
    onCloseStudio: () -> Unit,
    onEditScript: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current

    val script by viewModel.script.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val phase by viewModel.phase.collectAsStateWithLifecycle()
    val audioBars by viewModel.audioBars.collectAsStateWithLifecycle()
    val isMicStreamActive by viewModel.isMicStreamActive.collectAsStateWithLifecycle()
    val voiceScrollMultiplier by viewModel.voiceScrollMultiplier.collectAsStateWithLifecycle()
    val isVoiceSpeaking by viewModel.isVoiceSpeaking.collectAsStateWithLifecycle()
    val scrollResetCounter by viewModel.scrollResetCounter.collectAsStateWithLifecycle()
    val useFrontCamera by viewModel.useFrontCamera.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()

    val requiredPermissions = remember {
        arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
    }

    var hasPermissions by remember {
        mutableStateOf(
            requiredPermissions.all { perm ->
                ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
            }
        )
    }
    var hasRequestedOnce by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        hasRequestedOnce = true
        hasPermissions = requiredPermissions.all { perm -> result[perm] == true }
    }

    LaunchedEffect(Unit) {
        if (!hasPermissions) {
            permissionLauncher.launch(requiredPermissions)
        }
    }

    LaunchedEffect(hasPermissions) {
        viewModel.onPermissionsUpdated(hasPermissions)
    }

    // Re-check permissions & lifecycle pause/resume for polite pre-roll mic management
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    val granted = requiredPermissions.all { perm ->
                        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
                    }
                    hasPermissions = granted
                    if (granted && viewModel.phase.value is StudioPhase.Preview) {
                        viewModel.startPreRollMicMonitor()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    viewModel.stopPreRollMicMonitor()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopPreRollMicMonitor()
        }
    }

    // Keep screen awake while in Studio
    DisposableEffect(context) {
        val window = context.findActivity()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Dynamic Orientation Control:
    // - 16:9 Horizontal mode rotates the studio into native SENSOR_LANDSCAPE (both left & right)
    // - 9:16 Vertical mode, Review, Trimming, and exiting Studio always return cleanly to PORTRAIT
    // - Locks current orientation mid-countdown/recording so the screen never flips mid-take
    val isWideMode = settings.recordingAspectMode == RecordingAspectMode.WIDE_16_9
    val isInCameraPhase = hasPermissions &&
        phase !is StudioPhase.Review &&
        phase !is StudioPhase.Trimming
    val isCaptureLocked = phase is StudioPhase.Countdown || phase is StudioPhase.Recording

    LaunchedEffect(context, isInCameraPhase, isWideMode, isCaptureLocked) {
        val activity = context.findActivity() ?: return@LaunchedEffect
        activity.requestedOrientation = when {
            !isInCameraPhase -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            isCaptureLocked -> ActivityInfo.SCREEN_ORIENTATION_LOCKED
            isWideMode -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    DisposableEffect(context) {
        onDispose {
            context.findActivity()?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    // Track physical tilt angle in 16:9 mode to prompt flipping the phone sideways if still held upright
    var isPhysicallyPortrait by remember { mutableStateOf(false) }
    DisposableEffect(context, isInCameraPhase, isWideMode) {
        if (!isInCameraPhase || !isWideMode) {
            isPhysicallyPortrait = false
            return@DisposableEffect onDispose {}
        }
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                isPhysicallyPortrait = StudioOrientationHelper.resolvePhysicallyPortrait(
                    orientationDegrees = orientation,
                    currentlyPortrait = isPhysicallyPortrait,
                )
            }
        }
        if (listener.canDetectOrientation()) {
            listener.enable()
        }
        onDispose {
            listener.disable()
            isPhysicallyPortrait = false
        }
    }

    // Screen Rim Light Brightness Boost — elevates screen brightness for genuine face fill light
    // in BOTH Dark & Light modes, and restores original brightness cleanly when off or leaving.
    val isRimLightActiveOnCamera = isInCameraPhase && settings.rimLightEnabled

    DisposableEffect(context, isRimLightActiveOnCamera, settings.rimLightIntensity) {
        val window = context.findActivity()?.window
        if (window != null) {
            val params = window.attributes
            params.screenBrightness = if (isRimLightActiveOnCamera) {
                (0.76f + 0.24f * settings.rimLightIntensity).coerceIn(0.80f, 1.0f)
            } else {
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            window.attributes = params
        }
        onDispose {
            val w = context.findActivity()?.window
            if (w != null) {
                val params = w.attributes
                params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = params
            }
        }
    }

    // Sync Hardware Volume Down Shutter Bus (active only during camera studio capture phases)
    LaunchedEffect(isInCameraPhase, settings.volumeDownShutterEnabled) {
        HardwareShutterBus.isStudioCaptureActive = isInCameraPhase
        HardwareShutterBus.isVolumeDownShutterEnabled = settings.volumeDownShutterEnabled
    }

    DisposableEffect(Unit) {
        onDispose {
            HardwareShutterBus.isStudioCaptureActive = false
        }
    }

    LaunchedEffect(Unit) {
        HardwareShutterBus.shutterTrigger.collect {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            viewModel.onShutterPressed()
        }
    }

    // Handle Android Back press cleanly across studio phases
    BackHandler {
        when (phase) {
            is StudioPhase.Countdown -> viewModel.cancelCountdown()
            is StudioPhase.Recording -> viewModel.requestStopRecording()
            is StudioPhase.Review -> viewModel.retake()
            is StudioPhase.Trimming -> viewModel.cancelTrimEditor()
            is StudioPhase.Preview -> onCloseStudio()
        }
    }

    // Permission Gate
    if (!hasPermissions) {
        StudioPermissionGate(
            hasRequestedOnce = hasRequestedOnce,
            onRequestPermission = { permissionLauncher.launch(requiredPermissions) },
            onOpenSettings = {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                )
                context.startActivity(intent)
            },
            onBack = onCloseStudio,
        )
        return
    }

    val currentPhase = phase

    // Instant Take Review & Dedicated Trim/Cut Editor Phases
    if (currentPhase is StudioPhase.Review) {
        val shareChooserTitle = stringResource(R.string.review_share_chooser_title)
        TakeReviewScreen(
            videoFilePath = currentPhase.activeVideoPath,
            scriptTitle = script?.title.orEmpty(),
            recordedAtMillis = currentPhase.recordedAtMillis,
            aspectMode = currentPhase.aspectMode,
            isEdited = currentPhase.isEdited,
            saveState = currentPhase.saveState,
            shareState = currentPhase.shareState,
            onRetake = { viewModel.retake() },
            onTrimTake = { viewModel.openTrimEditor() },
            onEditScript = onEditScript,
            onSaveToPhone = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.saveTakeToGallery(context)
            },
            onShareTake = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.shareTake(context, shareChooserTitle)
            },
            onDismissShareError = { viewModel.dismissShareError() },
        )
        return
    }

    if (currentPhase is StudioPhase.Trimming) {
        TakeTrimEditorScreen(
            sourceVideoPath = currentPhase.originalVideoPath,
            editState = currentPhase.editState,
            waveformState = currentPhase.waveformState,
            silenceAnalysis = currentPhase.silenceAnalysis,
            renderState = currentPhase.renderState,
            onDurationResolved = viewModel::onTrimDurationResolved,
            onTrimDragStart = viewModel::onTrimDragStart,
            onTrimStartChange = viewModel::onTrimLeadingChanged,
            onTrimEndChange = viewModel::onTrimTrailingChanged,
            onSplitAt = viewModel::onTrimSplitAt,
            onSelectSegmentAt = viewModel::onTrimSelectSegmentAt,
            onToggleCutSelected = viewModel::onTrimToggleCutSelected,
            onApplyAutoSilenceTrim = viewModel::onApplyAutoSilenceTrim,
            onUndo = viewModel::onTrimUndo,
            onReset = viewModel::onTrimReset,
            onCancel = viewModel::cancelTrimEditor,
            onApplyCuts = { viewModel.applyTrimCuts(context) },
            onCancelRender = viewModel::cancelTrimRender,
            onDismissRenderError = viewModel::dismissTrimRenderError,
        )
        return
    }

    // CameraX Preview & VideoCapture State
    var showQuickDrawer by remember { mutableStateOf(false) }
    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var resolvedSelectorRef by remember { mutableStateOf<CameraSelector?>(null) }
    var cameraInfoRef by remember { mutableStateOf<CameraInfo?>(null) }
    var hasStandardEncoderProfiles by remember { mutableStateOf(true) }
    var previewUseCaseRef by remember { mutableStateOf<Preview?>(null) }
    var videoCaptureRef by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecordingRef by remember { mutableStateOf<Recording?>(null) }
    var activeFallbackRecorderRef by remember { mutableStateOf<FallbackSurfaceRecorder?>(null) }
    var fallbackAudioPollJob by remember { mutableStateOf<Job?>(null) }
    var hasRecordingStarted by remember { mutableStateOf(false) }
    var hasReceivedRecordedFrame by remember { mutableStateOf(false) }
    var isStoppingRecording by remember { mutableStateOf(false) }
    var pendingStopRequested by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
    }

    // Keep CameraX Preview & VideoCapture targetRotation synced when the display rotates in-place
    DisposableEffect(context, previewView, previewUseCaseRef, videoCaptureRef) {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val syncRotation = {
            if (activeRecordingRef == null && activeFallbackRecorderRef == null) {
                val rotation = previewView.display?.rotation
                if (rotation != null) {
                    previewUseCaseRef?.targetRotation = rotation
                    videoCaptureRef?.targetRotation = rotation
                }
            }
        }
        syncRotation()

        val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (previewView.display?.displayId == displayId) {
                    syncRotation()
                }
            }
        }
        displayManager?.registerDisplayListener(displayListener, null)
        onDispose {
            displayManager?.unregisterDisplayListener(displayListener)
        }
    }

    // Bind CameraX Preview (+ VideoCapture when standard hardware EncoderProfiles exist)
    DisposableEffect(lifecycleOwner, useFrontCamera) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)

        val listener = Runnable {
            try {
                val cameraProvider = cameraProviderFuture.get()
                val preferredSelector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                val resolvedSelector = when {
                    cameraProvider.hasCamera(preferredSelector) -> preferredSelector
                    cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                    cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                    else -> {
                        cameraError = "No camera detected on this device."
                        return@Runnable
                    }
                }

                val cameraInfo = cameraProvider.getCameraInfo(resolvedSelector)
                val supportsStandardProfiles = CameraEncoderProfileSupport.hasStandardEncoderProfiles(cameraInfo)

                val initialRotation = previewView.display?.rotation
                    ?: if (isWideMode) Surface.ROTATION_90 else Surface.ROTATION_0

                val preview = Preview.Builder()
                    .setTargetRotation(initialRotation)
                    .build()
                    .also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }

                cameraProvider.unbindAll()
                if (supportsStandardProfiles) {
                    val qualitySelector = QualitySelector.fromOrderedList(
                        listOf(Quality.FHD, Quality.HD, Quality.SD),
                        FallbackStrategy.lowerQualityOrHigherThan(Quality.SD),
                    )
                    val recorder = Recorder.Builder()
                        .setQualitySelector(qualitySelector)
                        .build()
                    val videoCapture = VideoCapture.Builder(recorder)
                        .setDynamicRange(DynamicRange.SDR)
                        .setTargetRotation(initialRotation)
                        .build()

                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        resolvedSelector,
                        preview,
                        videoCapture,
                    )
                    videoCaptureRef = videoCapture
                } else {
                    // Camera lacks standard vendor CamcorderProfile / EncoderProfiles (e.g. emulator
                    // or external UVC lens): bind Preview cleanly and record via FallbackSurfaceRecorder.
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        resolvedSelector,
                        preview,
                    )
                    videoCaptureRef = null
                }

                cameraProviderRef = cameraProvider
                resolvedSelectorRef = resolvedSelector
                cameraInfoRef = cameraInfo
                hasStandardEncoderProfiles = supportsStandardProfiles
                previewUseCaseRef = preview
                cameraError = null
            } catch (e: Exception) {
                cameraError = e.localizedMessage ?: "Unable to initialize camera."
            }
        }

        cameraProviderFuture.addListener(listener, mainExecutor)

        onDispose {
            fallbackAudioPollJob?.cancel()
            fallbackAudioPollJob = null
            val activeFallback = activeFallbackRecorderRef
            if (activeFallback != null) {
                runCatching { activeFallback.stopRecording() }
                runCatching { activeFallback.release() }
                activeFallbackRecorderRef = null
            }
            val activeRec = activeRecordingRef
            if (activeRec != null && !isStoppingRecording && hasRecordingStarted) {
                isStoppingRecording = true
                runCatching { activeRec.stop() }
            } else if (activeRec != null && !isStoppingRecording) {
                runCatching { activeRec.close() }
            }
            activeRecordingRef = null
            hasRecordingStarted = false
            hasReceivedRecordedFrame = false
            isStoppingRecording = false
            pendingStopRequested = false
            cameraProviderRef = null
            resolvedSelectorRef = null
            cameraInfoRef = null
            previewUseCaseRef = null
            videoCaptureRef = null
            runCatching {
                if (cameraProviderFuture.isDone) {
                    cameraProviderFuture.get().unbindAll()
                }
            }
        }
    }

    // Execute VideoCapture Start/Stop commands from StudioViewModel
    LaunchedEffect(Unit) {
        fun finalizeFallbackRecording(fallback: FallbackSurfaceRecorder) {
            fallbackAudioPollJob?.cancel()
            fallbackAudioPollJob = null
            val stoppedCleanly = fallback.stopRecording()

            // Re-bind Preview-only before releasing MediaRecorder so Camera2 detaches cleanly
            val provider = cameraProviderRef
            val selector = resolvedSelectorRef
            val preview = previewUseCaseRef
            if (provider != null && selector != null && preview != null) {
                runCatching {
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, selector, preview)
                }
            }

            fallback.release()
            activeFallbackRecorderRef = null
            hasRecordingStarted = false
            hasReceivedRecordedFrame = false
            isStoppingRecording = false
            pendingStopRequested = false

            val outFile = fallback.outputFile
            val hasUsableFile = outFile.exists() && outFile.length() > 1024L
            if (stoppedCleanly && hasUsableFile) {
                viewModel.onRecordingFinalized(outFile, null)
            } else {
                runCatching { outFile.delete() }
                viewModel.onRecordingFinalized(
                    null,
                    "Take was too short to save. Try recording for at least a second.",
                )
            }
        }

        viewModel.captureCommands.collect { command ->
            when (command) {
                StudioCaptureCommand.StartVideoCapture -> {
                    showQuickDrawer = false
                    // Ensure recorded video orientation matches the live rotated display (9:16 or 16:9)
                    val captureRotation = previewView.display?.rotation
                        ?: if (viewModel.settings.value.recordingAspectMode == RecordingAspectMode.WIDE_16_9) {
                            Surface.ROTATION_90
                        } else {
                            Surface.ROTATION_0
                        }
                    previewUseCaseRef?.targetRotation = captureRotation

                    val tempFile = File(
                        context.cacheDir,
                        "eyeline_take_${System.currentTimeMillis()}.mp4",
                    )

                    val vc = videoCaptureRef
                    if (vc != null) {
                        vc.targetRotation = captureRotation
                        hasRecordingStarted = false
                        hasReceivedRecordedFrame = false
                        isStoppingRecording = false
                        pendingStopRequested = false

                        val outputOptions = FileOutputOptions.Builder(tempFile).build()
                        @SuppressLint("MissingPermission")
                        val recording = vc.output
                            .prepareRecording(context, outputOptions)
                            .withAudioEnabled()
                            .start(ContextCompat.getMainExecutor(context)) { event ->
                                when (event) {
                                    is VideoRecordEvent.Start -> {
                                        hasRecordingStarted = true
                                        viewModel.onRecordingStarted()
                                    }
                                    is VideoRecordEvent.Status -> {
                                        val stats = event.recordingStats
                                        if (stats.recordedDurationNanos > 0L || stats.numBytesRecorded > 0L) {
                                            hasReceivedRecordedFrame = true
                                        }
                                        val audioStats = stats.audioStats
                                        if (audioStats.hasAudio()) {
                                            viewModel.onRecordingAudioAmplitude(
                                                amplitude = audioStats.audioAmplitude,
                                                isActiveStream = audioStats.audioState == AudioStats.AUDIO_STATE_ACTIVE,
                                            )
                                        }
                                        // If user tapped Stop while tracks were warming up, stop safely now
                                        if (pendingStopRequested && !isStoppingRecording && hasReceivedRecordedFrame) {
                                            isStoppingRecording = true
                                            activeRecordingRef?.stop()
                                        }
                                    }
                                    is VideoRecordEvent.Finalize -> {
                                        activeRecordingRef = null
                                        hasRecordingStarted = false
                                        hasReceivedRecordedFrame = false
                                        isStoppingRecording = false
                                        pendingStopRequested = false

                                        val hasUsableFile = tempFile.exists() &&
                                            tempFile.length() > 1024L &&
                                            event.recordingStats.recordedDurationNanos > 0L
                                        val audioState = event.recordingStats.audioStats.audioState
                                        val isRecoverableFinalize =
                                            !event.hasError() ||
                                                (event.error == VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE && hasUsableFile)

                                        if (!isRecoverableFinalize) {
                                            val msg = when {
                                                event.error == VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA ->
                                                    "Take was too short to save. Try recording for at least a second."
                                                audioState == AudioStats.AUDIO_STATE_SOURCE_ERROR ||
                                                    audioState == AudioStats.AUDIO_STATE_ENCODER_ERROR ->
                                                    "Microphone audio stream was unavailable. Please try again."
                                                else ->
                                                    "Recording stopped with an error (${event.error})."
                                            }
                                            runCatching { tempFile.delete() }
                                            viewModel.onRecordingFinalized(null, msg)
                                        } else {
                                            viewModel.onRecordingFinalized(tempFile, null)
                                        }
                                    }
                                }
                            }
                        activeRecordingRef = recording
                    } else if (!hasStandardEncoderProfiles) {
                        val provider = cameraProviderRef
                        val selector = resolvedSelectorRef
                        val preview = previewUseCaseRef
                        val cameraInfo = cameraInfoRef
                        if (provider == null || selector == null || preview == null || cameraInfo == null) {
                            viewModel.onRecordingFinalized(null, "Camera is not ready yet.")
                            return@collect
                        }

                        hasRecordingStarted = false
                        hasReceivedRecordedFrame = false
                        isStoppingRecording = false
                        pendingStopRequested = false

                        val orientationHint = cameraInfo.getSensorRotationDegrees(captureRotation)
                        val mainExecutor = ContextCompat.getMainExecutor(context)
                        lateinit var fallbackRecorder: FallbackSurfaceRecorder
                        fallbackRecorder = FallbackSurfaceRecorder(
                            context = context,
                            outputFile = tempFile,
                            orientationHintDegrees = orientationHint,
                            callbackExecutor = mainExecutor,
                            onStarted = {
                                hasRecordingStarted = true
                                viewModel.onRecordingStarted()
                                fallbackAudioPollJob?.cancel()
                                fallbackAudioPollJob = launch {
                                    var elapsedMs = 0L
                                    while (isActive && activeFallbackRecorderRef === fallbackRecorder) {
                                        viewModel.onRecordingAudioAmplitude(
                                            amplitude = fallbackRecorder.pollNormalizedAudioAmplitude(),
                                            isActiveStream = fallbackRecorder.isAudioActive(),
                                        )
                                        delay(65L)
                                        elapsedMs += 65L
                                        if (elapsedMs >= 650L) {
                                            hasReceivedRecordedFrame = true
                                            if (pendingStopRequested && !isStoppingRecording) {
                                                isStoppingRecording = true
                                                finalizeFallbackRecording(fallbackRecorder)
                                                break
                                            }
                                        }
                                    }
                                }
                            },
                            onError = { message ->
                                fallbackAudioPollJob?.cancel()
                                fallbackAudioPollJob = null
                                activeFallbackRecorderRef = null
                                hasRecordingStarted = false
                                hasReceivedRecordedFrame = false
                                isStoppingRecording = false
                                pendingStopRequested = false
                                runCatching {
                                    provider.unbindAll()
                                    provider.bindToLifecycle(lifecycleOwner, selector, preview)
                                }
                                runCatching { tempFile.delete() }
                                viewModel.onRecordingFinalized(null, message)
                            },
                        )

                        activeFallbackRecorderRef = fallbackRecorder
                        val fallbackCapture = VideoCapture.Builder(fallbackRecorder)
                            .setDynamicRange(DynamicRange.SDR)
                            .setTargetRotation(captureRotation)
                            .build()

                        runCatching {
                            provider.unbindAll()
                            provider.bindToLifecycle(
                                lifecycleOwner,
                                selector,
                                preview,
                                fallbackCapture,
                            )
                        }.onFailure { err ->
                            fallbackRecorder.release()
                            activeFallbackRecorderRef = null
                            runCatching {
                                provider.unbindAll()
                                provider.bindToLifecycle(lifecycleOwner, selector, preview)
                            }
                            runCatching { tempFile.delete() }
                            viewModel.onRecordingFinalized(
                                null,
                                err.localizedMessage ?: "Unable to start recording on this camera.",
                            )
                        }
                    } else {
                        viewModel.onRecordingFinalized(null, "Camera is not ready yet.")
                    }
                }

                StudioCaptureCommand.StopVideoCapture -> {
                    if (isStoppingRecording) return@collect

                    val fallback = activeFallbackRecorderRef
                    if (fallback != null) {
                        if (hasRecordingStarted && hasReceivedRecordedFrame) {
                            isStoppingRecording = true
                            finalizeFallbackRecording(fallback)
                        } else {
                            pendingStopRequested = true
                            launch {
                                delay(700L)
                                val currentFallback = activeFallbackRecorderRef
                                if (pendingStopRequested && !isStoppingRecording && currentFallback === fallback) {
                                    isStoppingRecording = true
                                    finalizeFallbackRecording(fallback)
                                }
                            }
                        }
                        return@collect
                    }

                    val rec = activeRecordingRef ?: return@collect
                    if (hasRecordingStarted && hasReceivedRecordedFrame) {
                        isStoppingRecording = true
                        rec.stop()
                    } else {
                        // Defer stop briefly until the muxer track has started to prevent MPEG4Writer errors
                        pendingStopRequested = true
                        launch {
                            delay(650L)
                            if (pendingStopRequested && !isStoppingRecording) {
                                isStoppingRecording = true
                                activeRecordingRef?.stop()
                            }
                        }
                    }
                }
            }
        }
    }

    val recordingPhase = currentPhase as? StudioPhase.Recording
    val countdownPhase = currentPhase as? StudioPhase.Countdown
    val isRecording = recordingPhase != null
    val isCountdown = countdownPhase != null
    val isPreview = currentPhase is StudioPhase.Preview
    val isScrollPaused = recordingPhase?.isScrollPaused == true
    val isAutoScrollingNow = recordingPhase != null &&
        recordingPhase.hasStartedCapture &&
        !recordingPhase.isLeadInHold &&
        !recordingPhase.isScrollPaused
    val elapsedSeconds = recordingPhase?.elapsedSeconds ?: 0L
    val displayError = cameraError ?: errorMessage

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(isRecording, showQuickDrawer) {
                detectTapGestures(
                    onTap = {
                        if (showQuickDrawer) {
                            showQuickDrawer = false
                        } else if (isRecording) {
                            viewModel.toggleScrollPause()
                        }
                    }
                )
            }
            .testTag("teleprompter_studio_screen"),
    ) {
        val isLandscapeLayout = maxWidth > maxHeight

        // Re-sync CameraX targetRotation cleanly whenever layout flips portrait <-> landscape
        LaunchedEffect(isLandscapeLayout, isWideMode) {
            if (activeRecordingRef == null && activeFallbackRecorderRef == null) {
                val rotation = previewView.display?.rotation
                if (rotation != null) {
                    previewUseCaseRef?.targetRotation = rotation
                    videoCaptureRef?.targetRotation = rotation
                }
            }
            previewView.requestLayout()
        }

        // Layer 1: Single permanently mounted full-screen CameraX PreviewView.
        // Never detached or reparented on rotation so the live camera feed stays seamless.
        AndroidView(
            factory = {
                (previewView.parent as? ViewGroup)?.removeView(previewView)
                previewView
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Layer 2: Full-Screen Framing Grid (adapts automatically to 9:16 vs 16:9 guides)
        FramingGridOverlay(
            visible = settings.showFramingGrid,
            isWideMode = isWideMode || isLandscapeLayout,
        )

        // Layer 3: Screen Rim Light Overlay (illuminates all 4 edges in both Portrait & Landscape)
        ScreenRimLightOverlay(
            enabled = settings.rimLightEnabled,
            tone = settings.rimLightTone,
            intensity = settings.rimLightIntensity,
        )

        if (isLandscapeLayout) {
            // =====================================================================
            // LANDSCAPE 16:9 CINEMA STUDIO LAYOUT (Phone Rotated Horizontally)
            // =====================================================================

            // Center-Top Stage: Top HUD Strip + Compact Teleprompter + Optional Rotate Prompt
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(start = 16.dp, end = 104.dp, top = 8.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Compact Top Strip (Close + Aspect Pill + Flip Camera | Center REC + Audio Meter)
                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.align(Alignment.CenterStart),
                    ) {
                        StudioCloseButton(
                            onClick = {
                                if (isRecording) {
                                    viewModel.requestStopRecording()
                                } else {
                                    onCloseStudio()
                                }
                            },
                        )

                        AspectModeTogglePill(
                            mode = settings.recordingAspectMode,
                            enabled = isPreview,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.toggleRecordingAspectMode()
                            },
                        )

                        AnimatedVisibility(visible = !isRecording) {
                            StudioFlipCameraButton(
                                enabled = isPreview,
                                onClick = { viewModel.toggleCameraFacing() },
                            )
                        }
                    }

                    StudioAudioAndRecCluster(
                        isRecording = isRecording,
                        elapsedSeconds = elapsedSeconds,
                        audioBars = audioBars,
                        isMicStreamActive = isMicStreamActive,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                // Compact Top-Centered Teleprompter leaving lower landscape frame unobstructed
                TeleprompterOverlay(
                    scriptText = script?.content.orEmpty(),
                    fontSizeSp = settings.fontSizeSp,
                    scrollSpeedLevel = settings.scrollSpeedLevel,
                    backgroundOpacity = settings.backgroundOpacity,
                    isAutoScrolling = isAutoScrollingNow,
                    isRecording = isRecording,
                    isScrollPaused = isScrollPaused,
                    scrollResetCounter = scrollResetCounter,
                    onTapTogglePause = { viewModel.toggleScrollPause() },
                    overlayHeight = 164.dp,
                    eyeLineTopOffset = 30.dp,
                    scrollSpeedMultiplier = if (settings.voicePacingEnabled) voiceScrollMultiplier else 1f,
                    isVoicePacingEnabled = settings.voicePacingEnabled,
                    isVoiceSpeaking = isVoiceSpeaking,
                    modifier = Modifier.widthIn(max = 540.dp),
                )

                // Micro-hint pill
                Text(
                    text = stringResource(
                        if (settings.voicePacingEnabled) {
                            R.string.studio_drag_hint_voice
                        } else {
                            R.string.studio_drag_hint
                        }
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.36f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )

                // Inline Error Banner
                if (displayError != null) {
                    StudioErrorBanner(
                        message = displayError,
                        onDismiss = {
                            cameraError = null
                            viewModel.clearError()
                        },
                        modifier = Modifier.widthIn(max = 540.dp),
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                // Smart non-blocking prompt if phone is still physically held upright
                AnimatedVisibility(
                    visible = isWideMode && isPreview && isPhysicallyPortrait,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(180)),
                ) {
                    LandscapeRotatePromptBanner(
                        onSwitchBackToVertical = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.toggleRecordingAspectMode()
                        },
                    )
                }
            }

            // Landscape Countdown anchored below the teleprompter
            if (countdownPhase != null) {
                CountdownOverlay(
                    secondsRemaining = countdownPhase.secondsRemaining,
                    onCancel = { viewModel.cancelCountdown() },
                    topPadding = 112.dp,
                    compact = true,
                )
            }

            // Floating Quick-Adjust Drawer to the left of the right-edge thumb rail
            if (!isCountdown) {
                AnimatedVisibility(
                    visible = showQuickDrawer,
                    enter = expandHorizontally(expandFrom = Alignment.End) + fadeIn(),
                    exit = shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut(tween(150)),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(end = 98.dp, top = 12.dp, bottom = 12.dp)
                        .widthIn(max = 360.dp),
                ) {
                    QuickAdjustDrawer(
                        settings = settings,
                        onFontSizeChange = viewModel::updateFontSize,
                        onScrollSpeedChange = viewModel::updateScrollSpeed,
                        onVoicePacingEnabledChange = viewModel::setVoicePacingEnabled,
                        onVoicePacingSensitivityChange = viewModel::updateVoicePacingSensitivity,
                        onBackgroundOpacityChange = viewModel::updateBackgroundOpacity,
                        onRimLightEnabledChange = viewModel::setRimLightEnabled,
                        onRimLightToneChange = viewModel::setRimLightTone,
                        onRimLightIntensityChange = viewModel::updateRimLightIntensity,
                        onVolumeDownShutterChange = viewModel::setVolumeDownShutterEnabled,
                        onCountdownSoundsChange = viewModel::setCountdownSoundsEnabled,
                        onThemeModeChange = viewModel::setThemeMode,
                        modifier = Modifier.heightIn(max = 300.dp),
                    )
                }

                // Right-Edge Ergonomic Vertical Shutter & Tool Rail
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.62f),
                                    Color.Black.copy(alpha = 0.84f),
                                )
                            )
                        )
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        StudioToolButton(
                            icon = Icons.Rounded.GridOn,
                            contentDescription = stringResource(R.string.studio_grid_toggle),
                            active = settings.showFramingGrid,
                            onClick = { viewModel.toggleFramingGrid() },
                            testTag = "studio_grid_toggle_button",
                            buttonSize = 46.dp,
                        )
                        StudioToolButton(
                            icon = Icons.Rounded.WbIncandescent,
                            contentDescription = stringResource(R.string.studio_rim_light_toggle),
                            active = settings.rimLightEnabled,
                            onClick = { viewModel.toggleRimLight() },
                            testTag = "studio_rim_light_toggle_button",
                            buttonSize = 46.dp,
                        )
                    }

                    StudioShutterButton(
                        isRecording = isRecording,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.onShutterPressed()
                        },
                        outerSize = 72.dp,
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        StudioToolButton(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.studio_reset_scroll),
                            active = false,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.resetScrollToTop()
                            },
                            testTag = "studio_reset_scroll_button",
                            buttonSize = 46.dp,
                        )
                        StudioToolButton(
                            icon = Icons.Rounded.Tune,
                            contentDescription = stringResource(R.string.studio_quick_controls),
                            active = showQuickDrawer,
                            onClick = { showQuickDrawer = !showQuickDrawer },
                            testTag = "studio_quick_controls_button",
                            buttonSize = 46.dp,
                        )
                    }
                }
            }
        } else {
            // =====================================================================
            // PORTRAIT 9:16 VERTICAL STUDIO LAYOUT
            // =====================================================================

            // Layer 4: Top Lens-Aligned HUD + Teleprompter Overlay
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Compact Studio Status Strip (Close | Top-Center Live Audio Bars & REC Timer | 9:16/16:9 Pill + Flip Camera)
                Box(modifier = Modifier.fillMaxWidth()) {
                    StudioCloseButton(
                        onClick = {
                            if (isRecording) {
                                viewModel.requestStopRecording()
                            } else {
                                onCloseStudio()
                            }
                        },
                        modifier = Modifier.align(Alignment.CenterStart),
                    )

                    StudioAudioAndRecCluster(
                        isRecording = isRecording,
                        elapsedSeconds = elapsedSeconds,
                        audioBars = audioBars,
                        isMicStreamActive = isMicStreamActive,
                        modifier = Modifier.align(Alignment.Center),
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.align(Alignment.CenterEnd),
                    ) {
                        AspectModeTogglePill(
                            mode = settings.recordingAspectMode,
                            enabled = isPreview,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.toggleRecordingAspectMode()
                            },
                        )

                        AnimatedVisibility(visible = !isRecording) {
                            StudioFlipCameraButton(
                                enabled = isPreview,
                                onClick = { viewModel.toggleCameraFacing() },
                            )
                        }
                    }
                }

                // Lens-Aligned Teleprompter Overlay right below the front camera lens
                TeleprompterOverlay(
                    scriptText = script?.content.orEmpty(),
                    fontSizeSp = settings.fontSizeSp,
                    scrollSpeedLevel = settings.scrollSpeedLevel,
                    backgroundOpacity = settings.backgroundOpacity,
                    isAutoScrolling = isAutoScrollingNow,
                    isRecording = isRecording,
                    isScrollPaused = isScrollPaused,
                    scrollResetCounter = scrollResetCounter,
                    onTapTogglePause = { viewModel.toggleScrollPause() },
                    overlayHeight = 232.dp,
                    scrollSpeedMultiplier = if (settings.voicePacingEnabled) voiceScrollMultiplier else 1f,
                    isVoicePacingEnabled = settings.voicePacingEnabled,
                    isVoiceSpeaking = isVoiceSpeaking,
                )

                // Unobtrusive One-Handed Micro-Hint Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            if (settings.voicePacingEnabled) {
                                R.string.studio_drag_hint_voice
                            } else {
                                R.string.studio_drag_hint
                            }
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.36f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }

                // Inline Error Banner if camera or recording reported an error
                if (displayError != null) {
                    StudioErrorBanner(
                        message = displayError,
                        onDismiss = {
                            cameraError = null
                            viewModel.clearError()
                        },
                    )
                }
            }

            // Layer 5: 3-Second Animated Countdown Overlay
            if (countdownPhase != null) {
                CountdownOverlay(
                    secondsRemaining = countdownPhase.secondsRemaining,
                    onCancel = { viewModel.cancelCountdown() },
                )
            }

            // Layer 6: Bottom Thumb-Zone Control Deck + Expandable Quick-Adjust Drawer
            if (!isCountdown) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.62f),
                                    Color.Black.copy(alpha = 0.84f),
                                )
                            )
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AnimatedVisibility(
                        visible = showQuickDrawer,
                        enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                        exit = shrinkVertically(tween(180)) + fadeOut(tween(160)),
                    ) {
                        QuickAdjustDrawer(
                            settings = settings,
                            onFontSizeChange = viewModel::updateFontSize,
                            onScrollSpeedChange = viewModel::updateScrollSpeed,
                            onVoicePacingEnabledChange = viewModel::setVoicePacingEnabled,
                            onVoicePacingSensitivityChange = viewModel::updateVoicePacingSensitivity,
                            onBackgroundOpacityChange = viewModel::updateBackgroundOpacity,
                            onRimLightEnabledChange = viewModel::setRimLightEnabled,
                            onRimLightToneChange = viewModel::setRimLightTone,
                            onRimLightIntensityChange = viewModel::updateRimLightIntensity,
                            onVolumeDownShutterChange = viewModel::setVolumeDownShutterEnabled,
                            onCountdownSoundsChange = viewModel::setCountdownSoundsEnabled,
                            onThemeModeChange = viewModel::setThemeMode,
                            modifier = Modifier.heightIn(max = 360.dp),
                        )
                    }

                    // One-Handed Bottom Studio Bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        // Left Cluster: Framing Grid + Screen Rim Light Quick Toggles
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StudioToolButton(
                                icon = Icons.Rounded.GridOn,
                                contentDescription = stringResource(R.string.studio_grid_toggle),
                                active = settings.showFramingGrid,
                                onClick = { viewModel.toggleFramingGrid() },
                                testTag = "studio_grid_toggle_button",
                            )

                            StudioToolButton(
                                icon = Icons.Rounded.WbIncandescent,
                                contentDescription = stringResource(R.string.studio_rim_light_toggle),
                                active = settings.rimLightEnabled,
                                onClick = { viewModel.toggleRimLight() },
                                testTag = "studio_rim_light_toggle_button",
                            )
                        }

                        // Center Hero: Tactile Morphing Record / Stop Shutter Button
                        StudioShutterButton(
                            isRecording = isRecording,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.onShutterPressed()
                            },
                        )

                        // Right Cluster: Reset Script to Top + Quick Adjust Controls Drawer
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StudioToolButton(
                                icon = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.studio_reset_scroll),
                                active = false,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.resetScrollToTop()
                                },
                                testTag = "studio_reset_scroll_button",
                            )

                            StudioToolButton(
                                icon = Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.studio_quick_controls),
                                active = showQuickDrawer,
                                onClick = { showQuickDrawer = !showQuickDrawer },
                                testTag = "studio_quick_controls_button",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(DarkCharcoalBg.copy(alpha = 0.65f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .testTag("studio_close_button"),
    ) {
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.studio_close),
            tint = Color.White,
        )
    }
}

@Composable
private fun StudioFlipCameraButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(DarkCharcoalBg.copy(alpha = if (enabled) 0.65f else 0.25f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .testTag("studio_flip_camera_button"),
    ) {
        Icon(
            imageVector = Icons.Rounded.Cameraswitch,
            contentDescription = stringResource(R.string.studio_flip_camera),
            tint = Color.White.copy(alpha = if (enabled) 1f else 0.4f),
        )
    }
}

@Composable
private fun StudioAudioAndRecCluster(
    isRecording: Boolean,
    elapsedSeconds: Long,
    audioBars: List<Float>,
    isMicStreamActive: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        AnimatedVisibility(visible = isRecording) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(TallyCrimson.copy(alpha = 0.90f))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("studio_rec_timer"),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                )
                Text(
                    text = ScriptMetricsCalculator.formatTimer(elapsedSeconds),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
            }
        }

        LiveAudioLevelMeter(
            bars = audioBars,
            isMicActive = isMicStreamActive,
        )
    }
}

@Composable
private fun StudioErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF4A1517).copy(alpha = 0.90f))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun StudioToolButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String,
    buttonSize: Dp = 50.dp,
) {
    val bgColor by animateColorAsState(
        targetValue = if (active) StudioAmber else DarkCharcoalBg.copy(alpha = 0.72f),
        animationSpec = tween(180),
        label = "tool_btn_bg",
    )
    val iconTint by animateColorAsState(
        targetValue = if (active) Color(0xFF1B1200) else Color.White,
        animationSpec = tween(180),
        label = "tool_btn_tint",
    )

    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(buttonSize)
            .clip(CircleShape)
            .background(bgColor)
            .border(
                width = 1.dp,
                color = if (active) StudioAmber else Color.White.copy(alpha = 0.18f),
                shape = CircleShape,
            )
            .testTag(testTag),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun StudioShutterButton(
    isRecording: Boolean,
    onClick: () -> Unit,
    outerSize: Dp = 78.dp,
) {
    val innerSize by animateDpAsState(
        targetValue = if (isRecording) (outerSize * 0.38f) else (outerSize * 0.77f),
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "shutter_size",
    )
    val innerCorner by animateDpAsState(
        targetValue = if (isRecording) 8.dp else (outerSize * 0.385f),
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "shutter_corner",
    )

    Box(
        modifier = Modifier
            .size(outerSize)
            .clip(CircleShape)
            .border(
                width = 3.5.dp,
                color = if (isRecording) TallyCrimson.copy(alpha = 0.9f) else Color.White,
                shape = CircleShape,
            )
            .clickable(onClick = onClick)
            .testTag("studio_shutter_button"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(innerSize)
                .clip(RoundedCornerShape(innerCorner))
                .background(TallyCrimson),
        )
    }
}

@Composable
private fun StudioPermissionGate(
    hasRequestedOnce: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                        RoundedCornerShape(22.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Videocam,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp),
                )
            }

            Text(
                text = stringResource(R.string.permission_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )

            Text(
                text = stringResource(R.string.permission_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = onRequestPermission,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("permission_grant_button"),
            ) {
                Text(
                    text = stringResource(R.string.permission_grant),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            if (hasRequestedOnce) {
                OutlinedButton(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("permission_settings_button"),
                ) {
                    Text(
                        text = stringResource(R.string.permission_settings),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            TextButton(
                onClick = onBack,
                modifier = Modifier.testTag("permission_back_button"),
            ) {
                Text(text = stringResource(R.string.permission_back))
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
