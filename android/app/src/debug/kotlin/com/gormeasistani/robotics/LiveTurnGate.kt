package com.gormeasistani.robotics

/** Bağlantı nesli ve tek uçuşta sorgu; saat monoton olmalı. */
internal class LiveTurnGate(private val now: () -> Long) {
    enum class Phase { CLOSED, CONNECTING, READY, WAITING }
    data class Timing(val firstTextMs: Long?, val completeMs: Long)

    var phase = Phase.CLOSED
        private set
    private var generation = 0L
    private var startedAt = 0L
    private var lastSentAt: Long? = null
    private var capturedAt = 0L
    private var firstTextMs: Long? = null

    fun begin(): Long {
        generation++
        phase = Phase.CONNECTING
        startedAt = now()
        lastSentAt = null
        return generation
    }

    fun current(token: Long) = token == generation && phase != Phase.CLOSED

    fun ready(token: Long) {
        if (current(token) && phase == Phase.CONNECTING) phase = Phase.READY
    }

    fun canSend(token: Long) = current(token) && phase == Phase.READY &&
        (lastSentAt == null || now() - lastSentAt!! >= 1_000L)

    fun sent(token: Long, captureTime: Long): Boolean {
        if (!canSend(token)) return false
        startedAt = now()
        lastSentAt = startedAt
        capturedAt = captureTime
        firstTextMs = null
        phase = Phase.WAITING
        return true
    }

    fun text(token: Long) {
        if (current(token) && phase == Phase.WAITING && firstTextMs == null) {
            firstTextMs = now() - capturedAt
        }
    }

    fun complete(token: Long): Timing? {
        if (!current(token) || phase != Phase.WAITING) return null
        phase = Phase.READY
        return Timing(firstTextMs, now() - capturedAt)
    }

    fun timedOut() = phase in listOf(Phase.CONNECTING, Phase.WAITING) && now() - startedAt >= 20_000L

    fun close() { generation++; phase = Phase.CLOSED }
}
