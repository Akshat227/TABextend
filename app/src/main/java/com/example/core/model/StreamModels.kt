package com.example.core.model

/**
 * Approved TabExtend adaptive streaming profiles.
 * BALANCED (1280x800 @ 30 FPS) matches the Lenovo TB-8304F1 native panel.
 */
enum class StreamProfile(
  val id: String,
  val label: String,
  val width: Int,
  val height: Int,
  val fps: Int,
  val targetBitrateKbps: Int,
) {
  LOW(
    id = "low",
    label = "Low • 960×600 @ 30 FPS",
    width = 960,
    height = 600,
    fps = 30,
    targetBitrateKbps = 2000,
  ),
  BALANCED(
    id = "balanced",
    label = "Balanced • 1280×800 @ 30 FPS",
    width = 1280,
    height = 800,
    fps = 30,
    targetBitrateKbps = 4500,
  ),
  HIGH(
    id = "high",
    label = "High • 1280×800 @ 60 FPS",
    width = 1280,
    height = 800,
    fps = 60,
    targetBitrateKbps = 8000,
  ),
  FULL_HD(
    id = "full_hd",
    label = "Full HD • 1920×1080 @ 60 FPS",
    width = 1920,
    height = 1080,
    fps = 60,
    targetBitrateKbps = 14000,
  ),
}

enum class SessionState(val displayName: String) {
  IDLE("Idle"),
  DISCOVERING("Discovering"),
  PAIRING("Pairing"),
  NEGOTIATING("Negotiating"),
  CREATING_DISPLAY("Creating Display"),
  CONFIGURING_DISPLAY("Configuring Display"),
  STARTING_STREAM("Starting Stream"),
  STREAMING("Streaming"),
  DEGRADED("Degraded"),
  RECONNECTING("Reconnecting"),
  DISCONNECTING("Disconnecting"),
  FAILED("Failed"),
}

enum class TransportMode(val label: String) {
  TCP_TBX("TCP TBX1 / Annex-B"),
  WEBSOCKET_BINARY("WebSocket Binary"),
  LOCAL_CODEC_SELFTEST("On-Device H.264 Self-Test"),
}

data class ConnectionConfig(
  val host: String = "192.168.1.50",
  val port: Int = 54120,
  val transportMode: TransportMode = TransportMode.TCP_TBX,
  val profile: StreamProfile = StreamProfile.BALANCED,
  val preferredDecoderName: String? = null,
  val allowSoftwareFallback: Boolean = true,
  val keepScreenOn: Boolean = true,
) {
  fun validate(): String? {
    if (transportMode == TransportMode.LOCAL_CODEC_SELFTEST) return null
    val trimmed = host.trim()
    if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) {
      return "Enter a valid host IP address or hostname."
    }
    if (port !in 1..65535) {
      return "Port must be between 1 and 65535."
    }
    return null
  }
}

data class DisplayDimensions(
  val width: Int,
  val height: Int,
)
