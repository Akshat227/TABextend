package com.example.ui

import android.app.Application
import android.view.Surface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.model.ConnectionConfig
import com.example.core.model.SessionState
import com.example.core.model.StreamProfile
import com.example.core.model.TransportMode
import com.example.decoder.CodecCapabilityInfo
import com.example.decoder.CodecDetector
import com.example.decoder.MediaCodecH264Decoder
import com.example.diagnostics.FrameStatsTracker
import com.example.diagnostics.StreamTelemetrySnapshot
import com.example.services.StreamingForegroundService
import com.example.transport.H264StreamReceiver
import com.example.transport.LocalCodecSelfTestReceiver
import com.example.transport.ReceiverEvent
import com.example.transport.TcpH264Receiver
import com.example.transport.WebSocketH264Receiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SessionLogEntry(
  val timestamp: String,
  val message: String,
  val isError: Boolean = false,
)

data class TabExtendUiState(
  val config: ConnectionConfig = ConnectionConfig(),
  val sessionState: SessionState = SessionState.IDLE,
  val isDisplayModeActive: Boolean = false,
  val detectedDecoders: List<CodecCapabilityInfo> = emptyList(),
  val selectedDecoder: CodecCapabilityInfo? = null,
  val isScanningDecoders: Boolean = true,
  val activeEndpoint: String? = null,
  val validationError: String? = null,
  val statusMessage: String = "Ready to connect",
  val videoWidth: Int = 1280,
  val videoHeight: Int = 800,
  val telemetry: StreamTelemetrySnapshot = StreamTelemetrySnapshot(),
  val logs: List<SessionLogEntry> = emptyList(),
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

  private val statsTracker = FrameStatsTracker()
  private val _uiState = MutableStateFlow(TabExtendUiState())
  val uiState: StateFlow<TabExtendUiState> = _uiState.asStateFlow()

  private var receiverJob: Job? = null
  private var decoder: MediaCodecH264Decoder? = null
  private var currentSurface: Surface? = null
  private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

  init {
    viewModelScope.launch {
      statsTracker.snapshot.collect { snap ->
        _uiState.update { it.copy(telemetry = snap) }
      }
    }
    rescanCodecs()
  }

  fun rescanCodecs() {
    viewModelScope.launch(Dispatchers.IO) {
      _uiState.update { it.copy(isScanningDecoders = true) }
      val found = CodecDetector.detectH264Decoders()
      val currentCfg = _uiState.value.config
      val chosen =
        CodecDetector.selectBestDecoder(
          decoders = found,
          preferredName = currentCfg.preferredDecoderName,
          allowSoftwareFallback = currentCfg.allowSoftwareFallback,
        )
      _uiState.update {
        it.copy(
          detectedDecoders = found,
          selectedDecoder = chosen,
          isScanningDecoders = false,
        )
      }
      val hwCount = found.count { it.isHardwareAccelerated }
      appendLog("Codec probe: ${found.size} AVC decoder(s) found ($hwCount hardware)")
    }
  }

  fun updateHost(host: String) {
    _uiState.update {
      it.copy(config = it.config.copy(host = host), validationError = null)
    }
  }

  fun updatePort(portText: String) {
    val parsed = portText.filter { it.isDigit() }.toIntOrNull() ?: 0
    _uiState.update {
      it.copy(config = it.config.copy(port = parsed), validationError = null)
    }
  }

  fun updateTransportMode(mode: TransportMode) {
    _uiState.update {
      it.copy(config = it.config.copy(transportMode = mode), validationError = null)
    }
  }

  fun updateProfile(profile: StreamProfile) {
    _uiState.update {
      it.copy(
        config = it.config.copy(profile = profile),
        videoWidth = profile.width,
        videoHeight = profile.height,
      )
    }
  }

  fun updatePreferredDecoder(codecName: String?) {
    _uiState.update { state ->
      val newCfg = state.config.copy(preferredDecoderName = codecName)
      val chosen =
        CodecDetector.selectBestDecoder(
          decoders = state.detectedDecoders,
          preferredName = codecName,
          allowSoftwareFallback = newCfg.allowSoftwareFallback,
        )
      state.copy(config = newCfg, selectedDecoder = chosen)
    }
  }

  fun updateAllowSoftwareFallback(allowed: Boolean) {
    _uiState.update { state ->
      val newCfg = state.config.copy(allowSoftwareFallback = allowed)
      val chosen =
        CodecDetector.selectBestDecoder(
          decoders = state.detectedDecoders,
          preferredName = newCfg.preferredDecoderName,
          allowSoftwareFallback = allowed,
        )
      state.copy(config = newCfg, selectedDecoder = chosen)
    }
  }

  fun updateKeepScreenOn(keepOn: Boolean) {
    _uiState.update { it.copy(config = it.config.copy(keepScreenOn = keepOn)) }
  }

  fun startReceiverSession() {
    val state = _uiState.value
    val err = state.config.validate()
    if (err != null) {
      _uiState.update { it.copy(validationError = err) }
      return
    }
    val chosenDecoder =
      state.selectedDecoder
        ?: CodecDetector.selectBestDecoder(
          state.detectedDecoders,
          state.config.preferredDecoderName,
          state.config.allowSoftwareFallback,
        )
    if (chosenDecoder == null) {
      val msg = "No eligible H.264 decoder available with current fallback policy."
      _uiState.update { it.copy(validationError = msg, sessionState = SessionState.FAILED) }
      appendLog(msg, isError = true)
      return
    }

    statsTracker.reset()
    _uiState.update {
      it.copy(
        validationError = null,
        selectedDecoder = chosenDecoder,
        isDisplayModeActive = true,
        sessionState = SessionState.NEGOTIATING,
        videoWidth = state.config.profile.width,
        videoHeight = state.config.profile.height,
        statusMessage = "Initializing ${chosenDecoder.name}…",
      )
    }

    val appCtx = getApplication<Application>()
    StreamingForegroundService.start(
      appCtx,
      "${state.config.transportMode.label} • ${state.config.profile.width}×${state.config.profile.height}",
    )
    appendLog("Session started (${state.config.transportMode.label}, decoder=${chosenDecoder.name})")

    currentSurface?.let { surf ->
      startDecoderAndStream(surf, state.config, chosenDecoder)
    }
  }

  fun onSurfaceAvailable(surface: Surface) {
    currentSurface = surface
    val state = _uiState.value
    if (state.isDisplayModeActive && receiverJob == null) {
      val chosen = state.selectedDecoder ?: return
      startDecoderAndStream(surface, state.config, chosen)
    }
  }

  fun onSurfaceDestroyed() {
    currentSurface = null
    if (_uiState.value.isDisplayModeActive) {
      stopPipelineOnly()
    }
  }

  fun stopReceiverSession(reason: String = "Session ended by user") {
    if (!_uiState.value.isDisplayModeActive && _uiState.value.sessionState == SessionState.IDLE) {
      return
    }
    _uiState.update {
      it.copy(
        sessionState = SessionState.DISCONNECTING,
        statusMessage = "Disconnecting…",
      )
    }
    stopPipelineOnly()
    StreamingForegroundService.stop(getApplication())
    _uiState.update {
      it.copy(
        isDisplayModeActive = false,
        sessionState = SessionState.IDLE,
        activeEndpoint = null,
        statusMessage = reason,
      )
    }
    appendLog(reason)
  }

  private fun startDecoderAndStream(
    surface: Surface,
    config: ConnectionConfig,
    chosenDecoder: CodecCapabilityInfo,
  ) {
    stopPipelineOnly()

    val h264Decoder =
      MediaCodecH264Decoder(
        statsTracker = statsTracker,
        onVideoSizeChanged = { w, h ->
          _uiState.update { it.copy(videoWidth = w, videoHeight = h) }
        },
        onError = { errorMsg ->
          appendLog(errorMsg, isError = true)
          _uiState.update {
            it.copy(
              sessionState = SessionState.FAILED,
              statusMessage = errorMsg,
            )
          }
        },
      )
    decoder = h264Decoder
    h264Decoder.start(
      surface = surface,
      codec = chosenDecoder,
      initialWidth = config.profile.width,
      initialHeight = config.profile.height,
    )

    val receiver: H264StreamReceiver =
      when (config.transportMode) {
        TransportMode.TCP_TBX -> TcpH264Receiver()
        TransportMode.WEBSOCKET_BINARY -> WebSocketH264Receiver()
        TransportMode.LOCAL_CODEC_SELFTEST -> LocalCodecSelfTestReceiver()
      }

    receiverJob =
      viewModelScope.launch {
        receiver.receive(config, chosenDecoder).collect { event ->
          when (event) {
            is ReceiverEvent.Connecting -> {
              _uiState.update {
                it.copy(
                  sessionState = SessionState.STARTING_STREAM,
                  activeEndpoint = event.endpoint,
                  statusMessage = "Connecting to ${event.endpoint}…",
                )
              }
              appendLog("Connecting to ${event.endpoint}")
            }
            is ReceiverEvent.Connected -> {
              _uiState.update {
                it.copy(
                  sessionState = SessionState.STREAMING,
                  activeEndpoint = event.endpoint,
                  statusMessage = "Streaming from ${event.endpoint}",
                )
              }
              appendLog("Connected: ${event.endpoint}")
            }
            is ReceiverEvent.AccessUnitReceived -> {
              decoder?.submitAccessUnit(event.unit)
            }
            is ReceiverEvent.Reconnecting -> {
              _uiState.update {
                it.copy(
                  sessionState = SessionState.RECONNECTING,
                  statusMessage = "Reconnecting (#${event.attempt} in ${event.delayMs}ms): ${event.reason}",
                )
              }
              appendLog("Reconnecting #${event.attempt}: ${event.reason}", isError = true)
            }
            is ReceiverEvent.Disconnected -> {
              appendLog("Stream disconnected: ${event.reason}")
            }
            is ReceiverEvent.Error -> {
              appendLog(event.message, isError = true)
              _uiState.update {
                it.copy(
                  sessionState = if (event.fatal) SessionState.FAILED else SessionState.DEGRADED,
                  statusMessage = event.message,
                )
              }
            }
          }
        }
      }
  }

  private fun stopPipelineOnly() {
    receiverJob?.cancel()
    receiverJob = null
    decoder?.stop()
    decoder = null
  }

  private fun appendLog(message: String, isError: Boolean = false) {
    val ts = synchronized(timeFmt) { timeFmt.format(Date()) }
    _uiState.update { state ->
      val updated = (listOf(SessionLogEntry(ts, message, isError)) + state.logs).take(40)
      state.copy(logs = updated)
    }
  }

  override fun onCleared() {
    stopPipelineOnly()
    super.onCleared()
  }
}
