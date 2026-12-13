package com.example

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.display.ImmersiveModeController
import com.example.services.StreamingForegroundService
import com.example.ui.DisplayModeView
import com.example.ui.MainViewModel
import com.example.ui.TabExtendMainScreen
import com.example.ui.theme.TabExtendTheme

class MainActivity : ComponentActivity() {

  private val viewModel: MainViewModel by viewModels()

  private val disconnectBroadcastReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action == StreamingForegroundService.BROADCAST_DISCONNECT_REQUESTED) {
          viewModel.stopReceiverSession("Disconnected from notification")
        }
      }
    }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    setContent {
      TabExtendTheme {
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()

        val notificationPermLauncher =
          rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
          ) { _ ->
            // Start receiver even if notification permission was denied; foreground service still runs.
            viewModel.startReceiverSession()
          }

        LaunchedEffect(uiState.isDisplayModeActive, uiState.config.keepScreenOn) {
          ImmersiveModeController.setDisplayMode(
            activity = this@MainActivity,
            enabled = uiState.isDisplayModeActive,
            keepScreenOn = uiState.config.keepScreenOn,
          )
        }

        DisposableEffect(Unit) {
          val filter = IntentFilter(StreamingForegroundService.BROADCAST_DISCONNECT_REQUESTED)
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(disconnectBroadcastReceiver, filter, RECEIVER_NOT_EXPORTED)
          } else {
            @Suppress("DEPRECATION")
            registerReceiver(disconnectBroadcastReceiver, filter)
          }
          onDispose {
            try {
              unregisterReceiver(disconnectBroadcastReceiver)
            } catch (_: Throwable) {
            }
          }
        }

        if (uiState.isDisplayModeActive) {
          DisplayModeView(
            uiState = uiState,
            onSurfaceAvailable = viewModel::onSurfaceAvailable,
            onSurfaceDestroyed = viewModel::onSurfaceDestroyed,
            onDisconnect = { viewModel.stopReceiverSession() },
          )
        } else {
          TabExtendMainScreen(
            uiState = uiState,
            onHostChange = viewModel::updateHost,
            onPortChange = viewModel::updatePort,
            onTransportChange = viewModel::updateTransportMode,
            onProfileChange = viewModel::updateProfile,
            onPreferredDecoderChange = viewModel::updatePreferredDecoder,
            onSoftwareFallbackChange = viewModel::updateAllowSoftwareFallback,
            onKeepScreenOnChange = viewModel::updateKeepScreenOn,
            onRescanCodecs = viewModel::rescanCodecs,
            onLaunchDisplay = {
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                  this@MainActivity,
                  Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
              ) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
              } else {
                viewModel.startReceiverSession()
              }
            },
          )
        }
      }
    }
  }

  override fun onDestroy() {
    if (isFinishing) {
      StreamingForegroundService.stop(this)
    }
    super.onDestroy()
  }
}
