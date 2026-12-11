package me.nathanfallet.reelay

import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.config.*
import io.ktor.server.testing.*
import me.nathanfallet.reelay.domain.usecases.comments.CreateCommentTriggerUseCase
import me.nathanfallet.reelay.domain.usecases.comments.PollCommentsUseCase
import me.nathanfallet.reelay.domain.usecases.media.DeleteMediaUseCase
import me.nathanfallet.reelay.domain.usecases.metrics.CaptureSnapshotUseCase
import me.nathanfallet.reelay.domain.usecases.publications.RegisterManualPublicationUseCase
import me.nathanfallet.reelay.domain.usecases.media.UploadMediaUseCase
import me.nathanfallet.reelay.domain.usecases.posts.CreatePostUseCase
import me.nathanfallet.reelay.domain.usecases.posts.UpdatePostUseCase
import me.nathanfallet.reelay.domain.usecases.publications.PublishPublicationUseCase
import me.nathanfallet.reelay.domain.usecases.publications.RetryPublicationUseCase
import me.nathanfallet.reelay.infrastructure.messaging.handlers.JobsHandler
import me.nathanfallet.reelay.infrastructure.scheduling.Scheduler
import org.koin.ktor.ext.get
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Boots the real `module()` — every Koin binding, every plugin, every route — on an in-memory H2.
 * A missing binding or a broken config otherwise only shows when someone runs the app by hand.
 */
class ApplicationTest {

    @Test
    fun theAppBootsAndAnswersItsProbe() = testApplication {
        environment {
            config = ApplicationConfig("application.test.conf")
        }
        application {
            module()
        }

        val response = client.get("/health")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("OK", response.bodyAsText())
    }

    @Test
    fun everyUseCaseAndJobResolves() = testApplication {
        environment {
            config = ApplicationConfig("application.test.conf")
        }
        application {
            module()
            // Koin resolves lazily: ask for the roots so a missing binding fails here, not at first use.
            get<CreatePostUseCase>()
            get<UpdatePostUseCase>()
            get<PublishPublicationUseCase>()
            get<RetryPublicationUseCase>()
            get<UploadMediaUseCase>()
            get<DeleteMediaUseCase>()
            get<PollCommentsUseCase>()
            get<CaptureSnapshotUseCase>()
            get<CreateCommentTriggerUseCase>()
            get<RegisterManualPublicationUseCase>()
            get<JobsHandler>()
            get<Scheduler>()
        }
        startApplication()
    }

    @Test
    fun aForgedMediaLinkIsNotFound() = testApplication {
        environment {
            config = ApplicationConfig("application.test.conf")
        }
        application {
            module()
        }

        assertEquals(HttpStatusCode.NotFound, client.get("/media-files/1/9999999999/forged/video.mp4").status)
    }

    @Test
    fun connectingAnUnconfiguredPlatformExplainsWhatToSet() = testApplication {
        environment {
            config = ApplicationConfig("application.test.conf")
        }
        application {
            module()
        }
        val noRedirects = createClient { followRedirects = false }

        val response = noRedirects.get("/accounts/connect/instagram")

        assertEquals(HttpStatusCode.Found, response.status)
        val location = response.headers[HttpHeaders.Location].orEmpty()
        assertTrue(location.startsWith("/accounts?error="), location)
        assertTrue(location.contains("Settings"), location)
    }

}
