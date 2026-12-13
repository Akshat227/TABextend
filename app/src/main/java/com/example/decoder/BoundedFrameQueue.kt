package com.example.decoder

import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

data class H264AccessUnit(
  val data: ByteArray,
  val captureTimestampUs: Long,
  val receivedTimeNs: Long,
  val isKeyFrame: Boolean,
  val isCodecConfig: Boolean,
  val sequence: Int,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is H264AccessUnit) return false
    return sequence == other.sequence &&
      captureTimestampUs == other.captureTimestampUs &&
      data.contentEquals(other.data)
  }

  override fun hashCode(): Int {
    var result = data.contentHashCode()
    result = 31 * result + sequence
    return result
  }
}

/**
 * Capacity-bounded queue preventing unbounded decode backlogs.
 * Drops stale non-keyframe inter-frames first when saturated, preserving
 * codec configuration (SPS/PPS) and IDR keyframes where possible.
 */
class BoundedFrameQueue(
  private val capacity: Int = 4,
) {
  init {
    require(capacity >= 2) { "BoundedFrameQueue capacity must be at least 2" }
  }

  private val lock = ReentrantLock()
  private val notEmpty = lock.newCondition()
  private val deque = ArrayDeque<H264AccessUnit>(capacity)
  private var closed = false
  private var droppedCount = 0L

  fun enqueue(unit: H264AccessUnit): Boolean =
    lock.withLock {
      if (closed) return false
      if (deque.size >= capacity) {
        val dropIdx = deque.indexOfFirst { !it.isCodecConfig && !it.isKeyFrame }
        if (dropIdx >= 0) {
          deque.removeAt(dropIdx)
          droppedCount++
        } else {
          val nonConfigIdx = deque.indexOfFirst { !it.isCodecConfig }
          if (nonConfigIdx >= 0) {
            deque.removeAt(nonConfigIdx)
            droppedCount++
          } else {
            // Queue filled entirely with codec config packets; drop oldest.
            deque.removeFirst()
            droppedCount++
          }
        }
      }
      deque.addLast(unit)
      notEmpty.signal()
      true
    }

  fun poll(timeoutMs: Long): H264AccessUnit? =
    lock.withLock {
      var remainingNs = TimeUnit.MILLISECONDS.toNanos(timeoutMs)
      while (deque.isEmpty() && !closed) {
        if (remainingNs <= 0L) return null
        remainingNs = notEmpty.awaitNanos(remainingNs)
      }
      if (deque.isEmpty()) null else deque.removeFirst()
    }

  fun clear() =
    lock.withLock {
      deque.clear()
    }

  fun close() =
    lock.withLock {
      closed = true
      deque.clear()
      notEmpty.signalAll()
    }

  fun size(): Int = lock.withLock { deque.size }

  fun droppedCount(): Long = lock.withLock { droppedCount }
}
