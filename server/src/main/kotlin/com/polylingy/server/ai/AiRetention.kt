package com.polylingy.server.ai

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Duration

/**
 * The texts of AI requests and answers are personal and kept for [days] days only (the privacy page says so). Every night, and once when the
 * server starts (it may have been stopped at night), the texts of older requests are emptied; the rows stay, for the quota and the bill.
 */
@Component
class AiRetention(
    private val store: AiStore,
    private val clock: Clock,
    @Value("\${polylingy.ai.retention-days:30}") private val days: Long,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @EventListener(ApplicationReadyEvent::class)
    @Scheduled(cron = "0 0 4 * * *", zone = "UTC")
    fun purge(): Int {
        val forgotten = store.forgetTexts(clock.instant().minus(Duration.ofDays(days)))
        if (forgotten > 0) log.info("Emptied the texts of {} old AI request(s)", forgotten)
        return forgotten
    }
}
