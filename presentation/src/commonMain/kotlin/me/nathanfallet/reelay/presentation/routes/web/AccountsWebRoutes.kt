package me.nathanfallet.reelay.presentation.routes.web

import io.ktor.server.freemarker.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.presentation.views.*

/** The accounts page: connect buttons per platform, the connected accounts and their cadence. */
fun Route.accountsWebRoutes(dependencies: DashboardWebRoutesDependencies) = with(dependencies) {
    get("/accounts") {
        val format = runtimeSettings.webFormat()
        val query = call.request.queryParameters
        val notice = query["connected"]?.let { NoticeView("Connected $it.", ok = true) } ?: call.notice()
        call.respond(
            FreeMarkerContent(
                "accounts.ftl",
                mapOf(
                    "view" to AccountsView(
                        layout = LayoutView("Accounts", "accounts"),
                        platforms = accounts.listPlatformsUseCase().map {
                            PlatformCardView(
                                slug = it.platform.slug,
                                label = it.platform.label,
                                configured = it.configured,
                                method = words(it.publicationMethod.name),
                                capabilities = it.capabilities.sortedBy { c -> c.ordinal }.map { c -> c.label },
                            )
                        },
                        accounts = accounts.listAccountsUseCase().map {
                            AccountView(
                                id = it.id,
                                platform = it.platform.label,
                                username = it.username,
                                displayName = it.displayName,
                                status = words(it.status.name),
                                statusClass = stateClass(it.status.name),
                                statusMessage = it.statusMessage,
                                maxPostsPerDay = it.maxPostsPerDay?.toString().orEmpty(),
                                minGapMinutes = it.minGapMinutes?.toString().orEmpty(),
                                connected = format.time(it.createdAt),
                                lastImport = it.lastImportAt?.let { at -> format.time(at) }
                                    ?: if (it.lastImportError == null) "Not yet" else "Never",
                                importError = it.lastImportError,
                            )
                        },
                        defaultMaxPostsPerDay = runtimeSettings.int(Setting.CADENCE_MAX_POSTS_PER_DAY).toString(),
                        defaultMinGapMinutes = runtimeSettings.int(Setting.CADENCE_MIN_GAP_MINUTES).toString(),
                        notice = notice,
                    )
                ),
            )
        )
    }
    post("/accounts/{id}/cadence") {
        val params = call.receiveParameters()
        webAction("/accounts") {
            fun field(name: String) = params[name]?.trim()?.takeIf { it.isNotEmpty() }?.let {
                it.toIntOrNull() ?: throw IllegalArgumentException("\"$it\" is not a whole number.")
            }
            accounts.updateAccountCadenceUseCase(call.longParameter("id"), field("maxPostsPerDay"), field("minGapMinutes"))
                ?: throw IllegalArgumentException("Account not found.")
            "Cadence saved."
        }
    }
    post("/accounts/{id}/import") {
        webAction("/accounts") {
            if (!accounts.queueImportUseCase(call.longParameter("id"))) throw IllegalArgumentException("Account not found.")
            "Import started: the posts already on the account appear under Posts in a moment, then get measured."
        }
    }
    post("/accounts/{id}/delete") {
        webAction("/accounts") {
            if (!accounts.deleteAccountUseCase(call.longParameter("id"))) throw IllegalArgumentException("Account not found.")
            "Account removed from reelay."
        }
    }
}
