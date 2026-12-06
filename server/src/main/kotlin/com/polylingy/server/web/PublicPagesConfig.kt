package com.polylingy.server.web

import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

/**
 * The public pages the sign-in consent screen of Google asks for: the home page, the privacy policy and the terms (static files in
 * `resources/static`). They are open to everyone and are not part of the API, so they are not in `docs/openapi.yaml`.
 */
@Configuration
class PublicPagesConfig : WebMvcConfigurer {
    override fun addViewControllers(registry: ViewControllerRegistry) {
        registry.addViewController("/privacy").setViewName("forward:/privacy.html")
        registry.addViewController("/terms").setViewName("forward:/terms.html")
    }
}
