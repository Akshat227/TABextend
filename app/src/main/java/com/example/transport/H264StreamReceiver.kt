package com.example.transport

import com.example.core.model.ConnectionConfig
import com.example.decoder.CodecCapabilityInfo
import com.example.decoder.H264AccessUnit
import kotlinx.coroutines.flow.Flow

sealed interface ReceiverEvent {
  data class Connecting(val endpoint: String) : ReceiverEvent
  data class Connected(val endpoint: String) : ReceiverEvent
  data class AccessUnitReceived(val unit: H264AccessUnit) : ReceiverEvent
  data class Reconnecting(val attempt: Int, val delayMs: Long, val reason: String) : ReceiverEvent
  data class Disconnected(val reason: String) : ReceiverEvent
  data class Error(val message: String, val fatal: Boolean) : ReceiverEvent
}

interface H264StreamReceiver {
  fun receive(
    config: ConnectionConfig,
    selectedDecoder: CodecCapabilityInfo,
  ): Flow<ReceiverEvent>
}

object ReconnectBackoff {
  private val delaysMs = longArrayOf(500L, 1000L, 2000L, 4000L, 8000L)

  fun delayForAttempt(attempt: Int): Long {
    val idx = (attempt - 1).coerceIn(0, delaysMs.lastIndex)
    return delaysMs[idx]
  }
}
