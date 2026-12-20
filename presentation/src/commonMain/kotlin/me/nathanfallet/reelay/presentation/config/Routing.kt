package me.nathanfallet.reelay.presentation.config

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.http.content.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.resources.*
import io.ktor.server.routing.*
import me.nathanfallet.reelay.presentation.routes.accounts.accountsRoutes
import me.nathanfallet.reelay.presentation.routes.alerts.alertsRoutes
import me.nathanfallet.reelay.presentation.routes.comments.commentsRoutes
import me.nathanfallet.reelay.presentation.routes.health.healthRoutes
import me.nathanfallet.reelay.presentation.routes.media.mediaRoutes
import me.nathanfallet.reelay.presentation.routes.posts.postsRoutes
import me.nathanfallet.reelay.presentation.routes.publications.publicationsRoutes
import me.nathanfallet.reelay.presentation.routes.media.mediaFileRoutes
import me.nathanfallet.reelay.presentation.routes.settings.settingsRoutes
import me.nathanfallet.reelay.presentation.routes.watch.watchRoutes
import me.nathanfallet.reelay.presentation.routes.web.accountsWebRoutes
import me.nathanfallet.reelay.presentation.routes.web.commentsWebRoutes
import me.nathanfallet.reelay.presentation.routes.web.dashboardWebRoutes
import me.nathanfallet.reelay.presentation.routes.web.loginWebRoutes
import me.nathanfallet.reelay.presentation.routes.web.postsWebRoutes
import me.nathanfallet.reelay.presentation.routes.web.statsWebRoutes
import me.nathanfallet.reelay.presentation.routes.web.watchWebRoutes
import me.nathanfallet.reelay.presentation.routes.web.oAuthWebRoutes
import me.nathanfallet.reelay.presentation.routes.webhooks.instagramWebhookRoutes
import me.nathanfallet.reelay.presentation.routes.web.settingsWebRoutes
import me.nathanfallet.reelay.presentation.routes.web.webRoutes
import org.koin.ktor.ext.get

fun Application.configureRouting() {
    install(Resources)
    install(IgnoreTrailingSlash)
    install(CORS) {
        allowMethod(HttpMethod.Options)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Delete)
        allowMethod(HttpMethod.Patch)
        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.XRequestId)
        exposeHeader(HttpHeaders.XRequestId)
        anyHost()
    }
    val accessToken = accessToken()
    routing {
        // Probe, which must answer without any authentication
        healthRoutes(get())

        // Signed media links, fetched by the platforms (Instagram downloads what it publishes)
        mediaFileRoutes(get())

        // JSON API
        settingsRoutes(get())
        accountsRoutes(get())
        mediaRoutes(get())
        postsRoutes(get())
        publicationsRoutes(get())
        commentsRoutes(get())
        alertsRoutes(get())
        watchRoutes(get())

        // Server-rendered web UI + its assets
        loginWebRoutes(accessToken)
        webRoutes(get())
        dashboardWebRoutes(get())
        statsWebRoutes(get())
        watchWebRoutes(get())
        postsWebRoutes(get())
        accountsWebRoutes(get())
        commentsWebRoutes(get())
        settingsWebRoutes(get())
        oAuthWebRoutes(get())

        // Platform webhooks (signed by the platform, open like the OAuth callbacks)
        instagramWebhookRoutes(get())
        staticResources("", "static")
    }
}
