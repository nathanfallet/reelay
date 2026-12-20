package me.nathanfallet.reelay.presentation.routes.accounts

import io.ktor.http.*
import io.ktor.server.resources.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import me.nathanfallet.reelay.api.requests.accounts.UpdateCadenceRequest
import me.nathanfallet.reelay.api.resources.accounts.AccountsApi
import me.nathanfallet.reelay.api.resources.accounts.CadenceApi
import me.nathanfallet.reelay.api.resources.accounts.PlatformsApi
import me.nathanfallet.reelay.api.responses.accounts.AccountsResponse
import me.nathanfallet.reelay.api.responses.accounts.PlatformsResponse
import me.nathanfallet.reelay.domain.usecases.accounts.*
import me.nathanfallet.reelay.domain.usecases.publications.CheckCadenceUseCase
import me.nathanfallet.reelay.domain.usecases.publications.QueueImportUseCase
import me.nathanfallet.reelay.presentation.extensions.postAction
import me.nathanfallet.reelay.presentation.mappers.accounts.toAccountResponse
import me.nathanfallet.reelay.presentation.mappers.accounts.toCadenceVerdictResponse
import me.nathanfallet.reelay.presentation.mappers.accounts.toPlatformResponse
import me.nathanfallet.reelay.presentation.mappers.accounts.toResponse
import kotlin.time.Clock
import kotlin.time.Instant

/** Use cases the account surfaces need. Shared by the HTTP routes here and the MCP tools. */
data class AccountsRoutesDependencies(
    val listPlatformsUseCase: ListPlatformsUseCase,
    val listAccountsUseCase: ListAccountsUseCase,
    val getAccountUseCase: GetAccountUseCase,
    val updateAccountCadenceUseCase: UpdateAccountCadenceUseCase,
    val deleteAccountUseCase: DeleteAccountUseCase,
    val checkCadenceUseCase: CheckCadenceUseCase,
    val queueImportUseCase: QueueImportUseCase,
    val listAccountSnapshotsUseCase: ListAccountSnapshotsUseCase,
)

fun Route.accountsRoutes(dependencies: AccountsRoutesDependencies) = with(dependencies) {
    get<PlatformsApi> {
        call.respond(PlatformsResponse(listPlatformsUseCase().map { it.toPlatformResponse() }))
    }
    get<AccountsApi> {
        call.respond(AccountsResponse(listAccountsUseCase().map { it.toAccountResponse() }))
    }
    get<AccountsApi.Id> { params ->
        val account = getAccountUseCase(params.id)
            ?: return@get call.respond(HttpStatusCode.NotFound, "Account ${params.id} not found")
        call.respond(account.toAccountResponse())
    }
    put<AccountsApi.Id.Cadence, UpdateCadenceRequest> { params, request ->
        val account = updateAccountCadenceUseCase(params.parent.id, request.maxPostsPerDay, request.minGapMinutes)
            ?: return@put call.respond(HttpStatusCode.NotFound, "Account ${params.parent.id} not found")
        call.respond(account.toAccountResponse())
    }
    postAction<AccountsApi.Id.Import> { params ->
        if (queueImportUseCase(params.parent.id)) call.respond(HttpStatusCode.Accepted)
        else call.respond(HttpStatusCode.NotFound, "Account ${params.parent.id} not found")
    }
    get<AccountsApi.Id.Snapshots> { params ->
        getAccountUseCase(params.parent.id)
            ?: return@get call.respond(HttpStatusCode.NotFound, "Account ${params.parent.id} not found")
        call.respond(listAccountSnapshotsUseCase(params.parent.id, params.days).toResponse(params.parent.id))
    }
    delete<AccountsApi.Id> { params ->
        if (deleteAccountUseCase(params.id)) call.respond(HttpStatusCode.NoContent)
        else call.respond(HttpStatusCode.NotFound, "Account ${params.id} not found")
    }
    get<CadenceApi> { params ->
        val at = params.at?.let { Instant.parse(it) } ?: Clock.System.now()
        call.respond(checkCadenceUseCase(params.accountId, at).toCadenceVerdictResponse())
    }
}
