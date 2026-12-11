package me.nathanfallet.reelay

import io.ktor.server.application.*
import io.ktor.server.netty.*
import me.nathanfallet.reelay.domain.di.domainModule
import me.nathanfallet.reelay.infrastructure.config.configureDatabase
import me.nathanfallet.reelay.infrastructure.config.configureMessageBroker
import me.nathanfallet.reelay.infrastructure.config.configureTelemetry
import me.nathanfallet.reelay.infrastructure.di.infrastructureModule
import me.nathanfallet.reelay.presentation.config.*
import me.nathanfallet.reelay.presentation.di.presentationModule
import org.koin.ktor.plugin.Koin

fun main(args: Array<String>): Unit = EngineMain.main(args)

fun Application.module() {
    install(Koin) {
        modules(
            domainModule,
            presentationModule,
            infrastructureModule,
        )
    }
    configureTelemetry()
    configureDatabase()
    configureSerialization()
    configureErrorHandling()
    configureMonitoring()
    configureSecurity()
    configureTemplating()
    configureRouting()
    configureMcp()
    configureMessageBroker()
}
