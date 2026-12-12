package me.nathanfallet.reelay.presentation.config

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.response.*
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.posts.PostLockedException
import me.nathanfallet.reelay.domain.services.MissingSettingException
import me.nathanfallet.reelay.domain.usecases.media.MediaInUseException

/**
 * Turns the domain's refusals into HTTP statuses with their message as the body, so routes only
 * coordinate: a request the rules refuse is a 400 (the message says why and what would work), a change
 * the state no longer allows a 409, a platform failure a 502 (429 when rate limited).
 */
fun Application.configureErrorHandling() {
    install(StatusPages) {
        exception<BadRequestException> { call, cause ->
            call.respondText(cause.message ?: "Bad request", status = HttpStatusCode.BadRequest)
        }
        exception<IllegalArgumentException> { call, cause ->
            call.respondText(cause.message ?: "Bad request", status = HttpStatusCode.BadRequest)
        }
        exception<MissingSettingException> { call, cause ->
            call.respondText(cause.message ?: "A setting is missing", status = HttpStatusCode.BadRequest)
        }
        exception<PostLockedException> { call, cause ->
            call.respondText(cause.message ?: "Conflict", status = HttpStatusCode.Conflict)
        }
        exception<MediaInUseException> { call, cause ->
            call.respondText(cause.message ?: "Conflict", status = HttpStatusCode.Conflict)
        }
        exception<PlatformException> { call, cause ->
            val status = when (cause) {
                is PlatformException.RateLimited -> HttpStatusCode.TooManyRequests
                is PlatformException.NotConfigured, is PlatformException.Unsupported -> HttpStatusCode.BadRequest
                else -> HttpStatusCode.BadGateway
            }
            call.respondText(cause.message ?: "Platform error", status = status)
        }
        exception<Throwable> { call, cause ->
            call.application.log.error("Unhandled error", cause)
            call.respondText(
                text = cause.message ?: "Internal server error",
                status = HttpStatusCode.InternalServerError,
            )
        }
    }
}
