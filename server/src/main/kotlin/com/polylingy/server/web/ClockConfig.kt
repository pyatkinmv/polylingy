package com.polylingy.server.web

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration
class ClockConfig {
    /** The server's clock; one bean so that tests may replace it. */
    @Bean
    fun clock(): Clock = Clock.systemUTC()
}
