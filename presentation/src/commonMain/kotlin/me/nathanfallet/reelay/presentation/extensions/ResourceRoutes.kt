package me.nathanfallet.reelay.presentation.extensions

import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.resources.post as resourcePost
import io.ktor.server.resources.put as resourcePut

/*
 * A typed resource route without a request body. Ktor's routing package also has `post<R>` and
 * `put<R>` (where R is the received body), so with both packages imported a one-type-argument call
 * is ambiguous: these name the resource variant explicitly.
 */

/** A POST on a typed resource that takes no body (an action such as cancel or retry). */
inline fun <reified T : Any> Route.postAction(noinline body: suspend RoutingContext.(T) -> Unit): Route =
    resourcePost<T>(body)

/** A PUT on a typed resource that takes no body. */
inline fun <reified T : Any> Route.putAction(noinline body: suspend RoutingContext.(T) -> Unit): Route =
    resourcePut<T>(body)
