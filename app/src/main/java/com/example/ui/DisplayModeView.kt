package com.example.ui

import android.view.SurfaceHolder
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.core.model.SessionState
import com.example.renderer.AspectRatioSurfaceView
import java.util.Locale

/**
 * Full-screen hardware-decoded display mode.
 * Removes all application chrome once frames arrive and strictly never forwards touch events.
 */
@Composable
fun DisplayModeView(
  uiState: TabExtendUiState,
  onSurfaceAvailable: (android.view.Surface) -> Unit,
  onSurfaceDestroyed: () -> Unit,
  onDisconnect: () -> Unit,
) {
  BackHandler(onBack = onDisconnect)

  var showHudOverlay by remember { mutableStateOf(false) }
  val waitingForFirstFrame = uiState.telemetry.framesDecoded == 0L

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(Color.Black)
        .testTag("display_mode_root"),
  ) {
    AndroidView(
      modifier = Modifier.align(Alignment.Center).testTag("display_surface_view"),
      factory = { ctx ->
        AspectRatioSurfaceView(ctx).apply {
          setVideoAspectRatio(uiState.videoWidth, uiState.videoHeight)
          holder.addCallback(
            object : SurfaceHolder.Callback {
              override fun surfaceCreated(holder: SurfaceHolder) {
                onSurfaceAvailable(holder.surface)
              }

              override fun surfaceChanged(
                holder: SurfaceHolder,
                format: Int,
                width: Int,
                height: Int,
              ) {
                // MediaCodec scales via VIDEO_SCALING_MODE_SCALE_TO_FIT automatically.
              }

              override fun surfaceDestroyed(holder: SurfaceHolder) {
                onSurfaceDestroyed()
              }
            }
          )
        }
      },
      update = { view ->
        view.setVideoAspectRatio(uiState.videoWidth, uiState.videoHeight)
      },
    )

    // Local-only double-tap corner zone to toggle disconnect HUD without forwarding input.
    Box(
      modifier =
        Modifier
          .align(Alignment.TopEnd)
          .size(120.dp)
          .pointerInput(Unit) {
            detectTapGestures(
              onDoubleTap = { showHudOverlay = !showHudOverlay }
            )
          }
          .testTag("display_hud_hotspot"),
    )

    AnimatedVisibility(
      visible = waitingForFirstFrame,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier.align(Alignment.Center),
    ) {
      Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        tonalElevation = 6.dp,
      ) {
        Column(
          modifier = Modifier.padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          if (uiState.sessionState != SessionState.FAILED) {
            CircularProgressIndicator(
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(32.dp),
            )
          }
          Text(
            text = uiState.statusMessage,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = stringResource(R.string.display_waiting_for_stream),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = stringResource(R.string.display_tap_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
          Spacer(modifier = Modifier.height(4.dp))
          Button(
            onClick = onDisconnect,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
              ),
            modifier = Modifier.testTag("display_cancel_button"),
          ) {
            Icon(Icons.Filled.Close, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.action_stop_receiver))
          }
        }
      }
    }

    AnimatedVisibility(
      visible = showHudOverlay && !waitingForFirstFrame,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier =
        Modifier
          .align(Alignment.TopEnd)
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .padding(16.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        tonalElevation = 8.dp,
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.TouchApp,
            contentDescription = stringResource(R.string.display_only_badge),
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(18.dp),
          )
          Column {
            Text(
              text =
                String.format(
                  Locale.US,
                  "%dx%d • %.1f FPS • %d kbps",
                  uiState.telemetry.videoWidth,
                  uiState.telemetry.videoHeight,
                  uiState.telemetry.currentFps,
                  uiState.telemetry.bitrateKbps,
                ),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "${uiState.telemetry.activeDecoderName} • p50 ${
                String.format(Locale.US, "%.1fms", uiState.telemetry.decodeP50Ms)
              }",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Button(
            onClick = onDisconnect,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
              ),
            modifier = Modifier.testTag("display_hud_disconnect_button"),
          ) {
            Text(stringResource(R.string.notification_action_disconnect))
          }
        }
      }
    }
  }
}
