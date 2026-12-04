package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CropLandscape
import androidx.compose.material.icons.rounded.CropPortrait
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.preferences.RecordingAspectMode
import com.example.ui.theme.DarkCharcoalBg
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.StudioAmber

/**
 * Pure helper for classifying physical device tilt angles from [android.view.OrientationEventListener].
 * Uses hysteresis bands so holding the phone near a 45° diagonal never causes UI flicker,
 * and treats [ORIENTATION_UNKNOWN] (flat on desk, tripod, or emulator) as non-blocking.
 */
object StudioOrientationHelper {
    const val ORIENTATION_UNKNOWN = -1

    fun resolvePhysicallyPortrait(
        orientationDegrees: Int,
        currentlyPortrait: Boolean,
    ): Boolean {
        if (orientationDegrees == ORIENTATION_UNKNOWN) return false
        val normalized = ((orientationDegrees % 360) + 360) % 360
        val isClearlyPortrait =
            normalized <= 35 || normalized >= 325 || normalized in 145..215
        val isClearlyLandscape =
            normalized in 55..125 || normalized in 235..305

        return when {
            isClearlyPortrait -> true
            isClearlyLandscape -> false
            else -> currentlyPortrait
        }
    }
}

/**
 * Compact one-tap aspect ratio pill (`9:16` / `16:9`) for the studio toolbar.
 * Switching to `16:9` rotates the studio into native horizontal (landscape) recording.
 */
@Composable
fun AspectModeTogglePill(
    mode: RecordingAspectMode,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isWide = mode == RecordingAspectMode.WIDE_16_9
    val bgColor by animateColorAsState(
        targetValue = when {
            !enabled && isWide -> StudioAmber.copy(alpha = 0.34f)
            !enabled -> DarkCharcoalBg.copy(alpha = 0.28f)
            isWide -> StudioAmber
            else -> DarkCharcoalBg.copy(alpha = 0.65f)
        },
        animationSpec = tween(180),
        label = "aspect_pill_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.48f)
            isWide -> Color(0xFF1B1200)
            else -> Color.White
        },
        animationSpec = tween(180),
        label = "aspect_pill_fg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.White.copy(alpha = 0.10f)
            isWide -> StudioAmber
            else -> Color.White.copy(alpha = 0.18f)
        },
        animationSpec = tween(180),
        label = "aspect_pill_border",
    )

    val cdText = stringResource(R.string.studio_aspect_toggle_cd)

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { contentDescription = cdText }
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .testTag("studio_aspect_toggle_pill"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .clip(CircleShape)
                .background(bgColor)
                .border(1.dp, borderColor, CircleShape)
                .padding(horizontal = 10.dp, vertical = 7.dp),
        ) {
            Icon(
                imageVector = if (isWide) Icons.Rounded.CropLandscape else Icons.Rounded.CropPortrait,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(
                    if (isWide) R.string.studio_aspect_wide_label else R.string.studio_aspect_vertical_label
                ),
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = contentColor,
            )
        }
    }
}

/**
 * Non-blocking amber guidance banner shown when `16:9` horizontal mode is active
 * while the device is still physically held upright. Automatically vanishes once
 * the creator flips the phone sideways into landscape.
 */
@Composable
fun LandscapeRotatePromptBanner(
    onSwitchBackToVertical: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(DarkCharcoalBg.copy(alpha = 0.88f))
            .border(1.dp, StudioAmber.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
            .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
            .testTag("landscape_rotate_prompt_banner"),
    ) {
        Icon(
            imageVector = Icons.Rounded.ScreenRotation,
            contentDescription = null,
            tint = StudioAmber,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = stringResource(R.string.studio_rotate_landscape_prompt),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
        )
        Box(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .clip(CircleShape)
                .background(StudioAmber.copy(alpha = 0.18f))
                .border(1.dp, StudioAmber.copy(alpha = 0.45f), CircleShape)
                .clickable(role = Role.Button, onClick = onSwitchBackToVertical)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("landscape_switch_vertical_button"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.studio_rotate_back_vertical),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = StudioAmber,
            )
        }
    }
}
