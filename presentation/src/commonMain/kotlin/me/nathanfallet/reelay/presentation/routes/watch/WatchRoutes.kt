package me.nathanfallet.reelay.presentation.routes.watch

import io.ktor.http.*
import io.ktor.server.resources.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import me.nathanfallet.reelay.api.requests.watch.FollowAccountRequest
import me.nathanfallet.reelay.api.resources.watch.OutliersApi
import me.nathanfallet.reelay.api.resources.watch.WatchedAccountsApi
import me.nathanfallet.reelay.api.resources.watch.WatchedVideoApi
import me.nathanfallet.reelay.api.responses.watch.WatchedAccountsResponse
import me.nathanfallet.reelay.domain.usecases.watch.*
import me.nathanfallet.reelay.presentation.extensions.postAction
import me.nathanfallet.reelay.presentation.mappers.watch.toResponse

/** Use cases the account watch needs. Shared by the HTTP routes here, the MCP tools and the web page. */
data class WatchRoutesDependencies(
    val followAccountUseCase: FollowAccountUseCase,
    val unfollowAccountUseCase: UnfollowAccountUseCase,
    val listWatchedAccountsUseCase: ListWatchedAccountsUseCase,
    val getWatchedAccountUseCase: GetWatchedAccountUseCase,
    val readWatchedAccountUseCase: ReadWatchedAccountUseCase,
    val findOutliersUseCase: FindOutliersUseCase,
    val getWatchedVideoUseCase: GetWatchedVideoUseCase,
)

fun Route.watchRoutes(dependencies: WatchRoutesDependencies) = with(dependencies) {
    get<WatchedAccountsApi> {
        call.respond(WatchedAccountsResponse(listWatchedAccountsUseCase().map { it.toResponse() }))
    }
    post<WatchedAccountsApi, FollowAccountRequest> { _, request ->
        call.respond(HttpStatusCode.Created, followAccountUseCase(request.username, request.niche).toResponse())
    }
    get<WatchedAccountsApi.Id> { params ->
        val detail = getWatchedAccountUseCase(params.id, params.days)
            ?: return@get call.respond(HttpStatusCode.NotFound, "Watched account ${params.id} not found")
        call.respond(detail.toResponse())
    }
    delete<WatchedAccountsApi.Id> { params ->
        if (unfollowAccountUseCase(params.id)) call.respond(HttpStatusCode.NoContent)
        else call.respond(HttpStatusCode.NotFound, "Watched account ${params.id} not found")
    }
    postAction<WatchedAccountsApi.Id.Read> { params ->
        val detail = readWatchedAccountUseCase(params.parent.id)
            ?: return@postAction call.respond(HttpStatusCode.NotFound, "Watched account ${params.parent.id} not found")
        call.respond(detail.toResponse())
    }
    get<OutliersApi> { params ->
        call.respond(findOutliersUseCase(params.minMultiple, params.days, params.niche, params.accountId, params.limit).toResponse())
    }
    get<WatchedVideoApi> { params ->
        val video = getWatchedVideoUseCase(params.url)
            ?: return@get call.respond(HttpStatusCode.NotFound, NOT_WATCHED)
        call.respond(video.toResponse())
    }
}

/** Why a post is unknown: only the posts of followed accounts are read. */
const val NOT_WATCHED = "This post is not from a followed account (or not read yet): follow its account first."
