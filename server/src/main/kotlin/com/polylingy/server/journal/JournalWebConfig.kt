package com.polylingy.server.journal

import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

/** The protocol and clock check of [SyncHeadersInterceptor] covers every path of the sync API, whichever component serves it. */
@Configuration
class JournalWebConfig(private val syncHeaders: SyncHeadersInterceptor) : WebMvcConfigurer {
    override fun addInterceptors(registry: InterceptorRegistry) {
        registry.addInterceptor(syncHeaders).addPathPatterns("/api/v1/sync/**")
    }
}
