package com.example.transport

import android.os.Build
import com.example.core.model.ConnectionConfig
import com.example.decoder.CodecCapabilityInfo
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Receives binary TBX1/Annex-B H.264 packets over local WebSocket (ws://host:port/stream).
 * Sends only a display-capability DEVICE_HELLO JSON handshake; never sends input events.
 */
class WebSocketH264Receiver(
  private val client: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(4, TimeUnit.SECONDS)
      .readTimeout(0, TimeUnit.MILLISECONDS)
      .pingInterval(5, TimeUnit.SECONDS)
      .build(),
) : H264StreamReceiver {

  override fun receive(
    config: ConnectionConfig,
    selectedDecoder: CodecCapabilityInfo,
  ): Flow<ReceiverEvent> =
    channelFlow {
      val host = config.host.trim()
      val port = config.port
      val url = "ws://$host:$port/stream"
      val parser = TbxFrameParser()

      val job =
        launch {
          var attempt = 0
          while (isActive) {
            val doneSignal = kotlinx.coroutines.CompletableDeferred<String>()
            if (attempt == 0) {
              trySend(ReceiverEvent.Connecting(url))
            }

            val request = Request.Builder().url(url).build()
            val ws =
              client.newWebSocket(
                request,
                object : WebSocketListener() {
                  override fun onOpen(webSocket: WebSocket, response: Response) {
                    attempt = 0
                    parser.reset()
                    val hello =
                      JSONObject()
                        .put("type", "DEVICE_HELLO")
                        .put("protocol_version", 1)
                        .put("device_model", Build.MODEL ?: "Android")
                        .put("android_api", Build.VERSION.SDK_INT)
                        .put("requested_width", config.profile.width)
                        .put("requested_height", config.profile.height)
                        .put("requested_fps", config.profile.fps)
                        .put("decoder", selectedDecoder.name)
                        .put("display_only", true)
                        .toString()
                    webSocket.send(hello)
                    trySend(ReceiverEvent.Connected(url))
                  }

                  override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    val unit = parser.parseSinglePacket(bytes.toByteArray())
                    if (unit != null) {
                      trySend(ReceiverEvent.AccessUnitReceived(unit))
                    }
                  }

                  override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                    doneSignal.complete(reason.ifBlank { "Closed ($code)" })
                  }

                  override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    doneSignal.complete(t.message ?: t.javaClass.simpleName)
                  }
                },
              )

            val reason =
              try {
                doneSignal.await()
              } catch (t: Throwable) {
                ws.cancel()
                throw t
              }
            if (!isActive) {
              ws.cancel()
              break
            }
            attempt++
            val delayMs = ReconnectBackoff.delayForAttempt(attempt)
            trySend(ReceiverEvent.Reconnecting(attempt, delayMs, reason))
            delay(delayMs)
          }
        }

      awaitClose { job.cancel() }
    }
}
