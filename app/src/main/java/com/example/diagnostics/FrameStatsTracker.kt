package com.example.diagnostics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

data class StreamTelemetrySnapshot(
  val framesReceived: Long = 0L,
  val framesDecoded: Long = 0L,
  val framesDroppedQueue: Long = 0L,
  val framesDroppedDecoder: Long = 0L,
  val currentFps: Float = 0f,
  val bitrateKbps: Int = 0,
  val decodeP50Ms: Float = 0f,
  val decodeP95Ms: Float = 0f,
  val decodeP99Ms: Float = 0f,
  val lastDecodeMs: Float = 0f,
  val queueDepth: Int = 0,
  val videoWidth: Int = 0,
  val videoHeight: Int = 0,
  val activeDecoderName: String = "None",
  val isHardwareDecoder: Boolean = false,
  val bytesReceived: Long = 0L,
)

/**
 * Computes rolling FPS, bitrate, and p50/p95/p99 decode latencies without
 * allocating unbounded sample buffers.
 */
class FrameStatsTracker(
  private val latencyWindowSize: Int = 120,
) {
  private val lock = ReentrantLock()
  private val _snapshot = MutableStateFlow(StreamTelemetrySnapshot())
  val snapshot: StateFlow<StreamTelemetrySnapshot> = _snapshot.asStateFlow()

  private val decodeSamplesMs = FloatArray(latencyWindowSize)
  private var sampleCursor = 0
  private var sampleCount = 0

  private var framesReceived = 0L
  private var framesDecoded = 0L
  private var framesDroppedDecoder = 0L
  private var bytesReceived = 0L
  private var videoWidth = 0
  private var videoHeight = 0
  private var activeDecoderName = "None"
  private var isHardwareDecoder = false

  private var windowStartNs = System.nanoTime()
  private var windowDecodedFrames = 0L
  private var windowBytes = 0L
  private var lastFps = 0f
  private var lastBitrateKbps = 0

  fun reset() {
    lock.withLock {
      framesReceived = 0L
      framesDecoded = 0L
      framesDroppedDecoder = 0L
      bytesReceived = 0L
      sampleCursor = 0
      sampleCount = 0
      windowStartNs = System.nanoTime()
      windowDecodedFrames = 0L
      windowBytes = 0L
      lastFps = 0f
      lastBitrateKbps = 0
      _snapshot.value = StreamTelemetrySnapshot()
    }
  }

  fun onDecoderConfigured(name: String, isHardware: Boolean, width: Int, height: Int) {
    lock.withLock {
      activeDecoderName = name
      isHardwareDecoder = isHardware
      if (width > 0 && height > 0) {
        videoWidth = width
        videoHeight = height
      }
      publishLocked(queueDepth = 0, droppedQueue = 0L)
    }
  }

  fun onVideoSizeChanged(width: Int, height: Int) {
    lock.withLock {
      videoWidth = width
      videoHeight = height
      publishLocked(queueDepth = 0, droppedQueue = 0L)
    }
  }

  fun onAccessUnitReceived(byteCount: Int, queueDepth: Int, droppedQueue: Long) {
    lock.withLock {
      framesReceived++
      bytesReceived += byteCount
      windowBytes += byteCount
      maybeRollWindowLocked()
      publishLocked(queueDepth = queueDepth, droppedQueue = droppedQueue)
    }
  }

  fun onFrameDecoded(decodeDurationNs: Long, queueDepth: Int, droppedQueue: Long) {
    lock.withLock {
      framesDecoded++
      windowDecodedFrames++
      val ms = (decodeDurationNs / 1_000_000.0).toFloat().coerceAtLeast(0f)
      decodeSamplesMs[sampleCursor] = ms
      sampleCursor = (sampleCursor + 1) % latencyWindowSize
      if (sampleCount < latencyWindowSize) sampleCount++
      maybeRollWindowLocked()
      publishLocked(queueDepth = queueDepth, droppedQueue = droppedQueue, lastMs = ms)
    }
  }

  fun onDecoderDrop(queueDepth: Int, droppedQueue: Long) {
    lock.withLock {
      framesDroppedDecoder++
      publishLocked(queueDepth = queueDepth, droppedQueue = droppedQueue)
    }
  }

  private fun maybeRollWindowLocked() {
    val now = System.nanoTime()
    val elapsedNs = now - windowStartNs
    if (elapsedNs >= 1_000_000_000L) {
      val seconds = elapsedNs / 1_000_000_000.0
      lastFps = (windowDecodedFrames / seconds).toFloat()
      lastBitrateKbps = ((windowBytes * 8.0) / (seconds * 1000.0)).toInt()
      windowStartNs = now
      windowDecodedFrames = 0L
      windowBytes = 0L
    }
  }

  private fun publishLocked(
    queueDepth: Int,
    droppedQueue: Long,
    lastMs: Float = _snapshot.value.lastDecodeMs,
  ) {
    val (p50, p95, p99) = computePercentilesLocked()
    _snapshot.value =
      StreamTelemetrySnapshot(
        framesReceived = framesReceived,
        framesDecoded = framesDecoded,
        framesDroppedQueue = droppedQueue,
        framesDroppedDecoder = framesDroppedDecoder,
        currentFps = lastFps,
        bitrateKbps = lastBitrateKbps,
        decodeP50Ms = p50,
        decodeP95Ms = p95,
        decodeP99Ms = p99,
        lastDecodeMs = lastMs,
        queueDepth = queueDepth,
        videoWidth = videoWidth,
        videoHeight = videoHeight,
        activeDecoderName = activeDecoderName,
        isHardwareDecoder = isHardwareDecoder,
        bytesReceived = bytesReceived,
      )
  }

  private fun computePercentilesLocked(): Triple<Float, Float, Float> {
    if (sampleCount == 0) return Triple(0f, 0f, 0f)
    val sorted = FloatArray(sampleCount)
    System.arraycopy(decodeSamplesMs, 0, sorted, 0, sampleCount)
    sorted.sort()
    fun pct(p: Double): Float {
      val idx = ((sorted.size - 1) * p).toInt().coerceIn(0, sorted.size - 1)
      return sorted[idx]
    }
    return Triple(pct(0.50), pct(0.95), pct(0.99))
  }
}
