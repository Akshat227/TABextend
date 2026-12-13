package com.example.transport

import com.example.core.model.ConnectionConfig
import com.example.decoder.CodecCapabilityInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * Connects to a Windows/desktop test server over TCP (TBX1 or raw Annex-B)
 * with exponential backoff reconnect and strictly zero outbound input events.
 */
class TcpH264Receiver : H264StreamReceiver {

  override fun receive(
    config: ConnectionConfig,
    selectedDecoder: CodecCapabilityInfo,
  ): Flow<ReceiverEvent> =
    flow {
      val host = config.host.trim()
      val port = config.port
      val endpoint = "$host:$port"
      val parser = TbxFrameParser()
      var attempt = 0

      while (currentCoroutineContext().isActive) {
        val socket = Socket()
        try {
          if (attempt == 0) {
            emit(ReceiverEvent.Connecting(endpoint))
          }
          socket.tcpNoDelay = true
          socket.receiveBufferSize = 256 * 1024
          socket.soTimeout = 5_000
          socket.connect(InetSocketAddress(host, port), 4_000)

          attempt = 0
          parser.reset()
          emit(ReceiverEvent.Connected(endpoint))

          val input = socket.getInputStream()
          val readBuf = ByteArray(32 * 1024)

          while (currentCoroutineContext().isActive) {
            val bytesRead =
              try {
                input.read(readBuf)
              } catch (_: SocketTimeoutException) {
                continue
              }
            if (bytesRead < 0) {
              throw IOException("Stream closed by host ($endpoint)")
            }
            val units = parser.feed(readBuf, bytesRead)
            for (unit in units) {
              emit(ReceiverEvent.AccessUnitReceived(unit))
            }
          }
        } catch (t: Throwable) {
          if (!currentCoroutineContext().isActive) break
          attempt++
          val delayMs = ReconnectBackoff.delayForAttempt(attempt)
          emit(
            ReceiverEvent.Reconnecting(
              attempt = attempt,
              delayMs = delayMs,
              reason = t.message ?: t.javaClass.simpleName,
            )
          )
          delay(delayMs)
        } finally {
          try {
            socket.close()
          } catch (_: Throwable) {
          }
        }
      }
      emit(ReceiverEvent.Disconnected("Stopped"))
    }.flowOn(Dispatchers.IO)
}
