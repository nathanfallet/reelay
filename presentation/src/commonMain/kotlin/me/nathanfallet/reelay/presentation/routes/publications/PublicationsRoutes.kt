package me.nathanfallet.reelay.presentation.routes.publications

import io.ktor.http.*
import io.ktor.server.resources.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import me.nathanfallet.reelay.api.resources.publications.AccountsStatsApi
import me.nathanfallet.reelay.api.resources.publications.CompareStatsApi
import me.nathanfallet.reelay.api.resources.publications.PostsStatsApi
import me.nathanfallet.reelay.api.resources.publications.PublicationsApi
import me.nathanfallet.reelay.api.resources.publications.TopStatsApi
import me.nathanfallet.reelay.api.responses.metrics.RetentionCurvesResponse
import me.nathanfallet.reelay.api.responses.metrics.SnapshotsResponse
import me.nathanfallet.reelay.api.responses.publications.AccountsOverviewResponse
import me.nathanfallet.reelay.api.responses.publications.PostPerformanceListResponse
import me.nathanfallet.reelay.api.responses.publications.PublicationStatsListResponse
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.usecases.metrics.*
import me.nathanfallet.reelay.domain.usecases.publications.RetryPublicationUseCase
import me.nathanfallet.reelay.presentation.extensions.postAction
import me.nathanfallet.reelay.presentation.extensions.parseIds
import me.nathanfallet.reelay.presentation.extensions.parsePlatform
import me.nathanfallet.reelay.presentation.extensions.parsePublicationStates
import me.nathanfallet.reelay.presentation.mappers.publications.toComparisonResponse
import me.nathanfallet.reelay.presentation.mappers.publications.toPublicationResponse
import me.nathanfallet.reelay.presentation.mappers.publications.toPublicationStatsResponse
import me.nathanfallet.reelay.presentation.mappers.publications.toRetentionCurveResponse
import me.nathanfallet.reelay.presentation.mappers.publications.toResponse
import me.nathanfallet.reelay.presentation.mappers.publications.toSnapshotResponse
import kotlin.time.Instant

/** Use cases the publication and stats surfaces need. Shared by the HTTP routes here and the MCP tools. */
data class PublicationsRoutesDependencies(
    val listPublicationStatsUseCase: ListPublicationStatsUseCase,
    val getPublicationMetricsUseCase: GetPublicationMetricsUseCase,
    val captureSnapshotUseCase: CaptureSnapshotUseCase,
    val retryPublicationUseCase: RetryPublicationUseCase,
    val topPublicationsUseCase: TopPublicationsUseCase,
    val comparePublicationsUseCase: ComparePublicationsUseCase,
    val listRetentionCurvesUseCase: ListRetentionCurvesUseCase,
    val captureRetentionUseCase: CaptureRetentionUseCase,
    val getAccountsOverviewUseCase: GetAccountsOverviewUseCase,
    val listPostPerformanceUseCase: ListPostPerformanceUseCase,
    val getViewsCurveUseCase: GetViewsCurveUseCase,
)

fun Route.publicationsRoutes(dependencies: PublicationsRoutesDependencies) = with(dependencies) {
    get<PublicationsApi> { params ->
        val states = parsePublicationStates(params.states) ?: setOf(PublicationState.PUBLISHED)
        val stats = listPublicationStatsUseCase(states, params.accountId, parsePlatform(params.platform), params.limit)
        call.respond(PublicationStatsListResponse(stats.map { it.toPublicationStatsResponse() }))
    }
    get<PublicationsApi.Id.Metrics> { params ->
        call.respond(SnapshotsResponse(getPublicationMetricsUseCase(params.parent.id).map { it.toSnapshotResponse() }))
    }
    postAction<PublicationsApi.Id.Metrics> { params ->
        val snapshot = captureSnapshotUseCase(params.parent.id, scheduled = false)
            ?: return@postAction call.respond(HttpStatusCode.NotFound, "Publication ${params.parent.id} is not live")
        call.respond(snapshot.toSnapshotResponse())
    }
    get<PublicationsApi.Id.Retention> { params ->
        val curves = listRetentionCurvesUseCase(params.parent.id)
        call.respond(RetentionCurvesResponse(curves.map { it.toRetentionCurveResponse() }))
    }
    postAction<PublicationsApi.Id.Retention> { params ->
        val curve = captureRetentionUseCase(params.parent.id)
            ?: return@postAction call.respond(HttpStatusCode.NotFound, NO_RETENTION)
        call.respond(curve.toRetentionCurveResponse())
    }
    postAction<PublicationsApi.Id.Retry> { params ->
        val publication = retryPublicationUseCase(params.parent.id)
            ?: return@postAction call.respond(HttpStatusCode.NotFound, "Publication ${params.parent.id} not found")
        call.respond(publication.toPublicationResponse())
    }
    get<PublicationsApi.Id.Curve> { params ->
        val curve = getViewsCurveUseCase(params.parent.id)
            ?: return@get call.respond(HttpStatusCode.NotFound, "Publication ${params.parent.id} not found")
        call.respond(curve.toResponse())
    }
    get<AccountsStatsApi> { params ->
        call.respond(AccountsOverviewResponse(getAccountsOverviewUseCase(params.days).map { it.toResponse() }))
    }
    get<PostsStatsApi> { params ->
        val since = params.since?.let { runCatching { Instant.parse(it) }.getOrNull() ?: throw IllegalArgumentException("\"since\" is not an ISO-8601 instant.") }
        val until = params.until?.let { runCatching { Instant.parse(it) }.getOrNull() ?: throw IllegalArgumentException("\"until\" is not an ISO-8601 instant.") }
        val posts = listPostPerformanceUseCase(params.accountId, since, until, params.trialOnly, params.limit)
        call.respond(PostPerformanceListResponse(posts.map { it.toResponse() }))
    }
    get<TopStatsApi> { params ->
        val top = topPublicationsUseCase(params.accountId, parsePlatform(params.platform), params.days, params.limit)
        call.respond(PublicationStatsListResponse(top.map { it.toPublicationStatsResponse() }))
    }
    get<CompareStatsApi> { params ->
        val comparison = comparePublicationsUseCase(
            parseIds(params.publicationIds), params.accountId, parsePlatform(params.platform), params.ageHours, params.limit,
        )
        call.respond(comparison.toComparisonResponse())
    }
}

/** Why a retention read gives nothing. */
const val NO_RETENTION = "No retention curve: the publication is not live, its platform's API has none " +
        "(only YouTube gives one), or YouTube has not computed it yet."
