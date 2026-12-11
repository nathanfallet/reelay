plugins {
    alias(libs.plugins.jvm)
    alias(libs.plugins.serialization)
    alias(libs.plugins.kover)
    alias(libs.plugins.maven)
    alias(libs.plugins.exposed)
}

mavenPublishing {
    publishToMavenCentral()
    signAllPublications()
    pom {
        name.set("reelay-infrastructure")
        description.set("Implementations of the reelay domain contracts: database, messaging, storage, platform adapters.")
        url.set(project.ext.get("url")?.toString())
        licenses {
            license {
                name.set(project.ext.get("license.name")?.toString())
                url.set(project.ext.get("license.url")?.toString())
            }
        }
        developers {
            developer {
                id.set(project.ext.get("developer.id")?.toString())
                name.set(project.ext.get("developer.name")?.toString())
                email.set(project.ext.get("developer.email")?.toString())
                url.set(project.ext.get("developer.url")?.toString())
            }
        }
        scm {
            url.set(project.ext.get("scm.url")?.toString())
        }
    }
}

// JVM only, unlike the other library modules: everything here (JDBC, javax.crypto, the file system,
// the platform HTTP adapters) lives on the server.
kotlin {
    jvmToolchain(21)
    compilerOptions {
        optIn.add("kotlin.uuid.ExperimentalUuidApi")
        optIn.add("kotlin.time.ExperimentalTime")
    }
}

dependencies {
    api(projects.api)
    api(projects.domain)

    api(libs.bundles.exposed)
    api(libs.bundles.flyway)
    api(libs.hikari)
    api(libs.mysql)

    api(libs.kourier.client.robust)
    api(libs.bundles.opentelemetry)

    api(libs.ktor.client.core)
    api(libs.ktor.client.cio)
    api(libs.ktor.client.content.negotiation)
    api(libs.ktor.serialization.kotlinx.json)

    api(libs.koin.ktor)
    api(libs.ktor.server.core)
    api(libs.ktor.server.call.id)
    api(libs.kotlinx.coroutines.slf4j)

    testImplementation(kotlin("test"))
    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testImplementation(libs.tests.mockk)
    testImplementation(libs.tests.coroutines)
    testImplementation(libs.ktor.client.mock)
    // A real MDC: without an SLF4J binding it is a no-op and the request-id tests see nothing.
    testImplementation(libs.logback.classic)
    testImplementation(libs.opentelemetry.sdk.testing)
    testImplementation(libs.h2)
    testImplementation(libs.exposed.migration.jdbc)
    testImplementation(libs.tests.testcontainers.mysql)
}

tasks.test {
    useJUnitPlatform()
}

// Same entry point as the multiplatform modules, so `./gradlew jvmTest` runs every test.
tasks.register("jvmTest") {
    dependsOn("test")
}

/*
 * `./gradlew :infrastructure:generateMigrations` — starts a throwaway MySQL (Testcontainers, so Docker
 * must be running), replays every migration already in `db/migration` with Flyway, diffs the result
 * against the Exposed tables and writes the missing DDL as a new `V<timestamp>__….sql`. It never
 * applies anything: the app does, through Flyway, at boot.
 *
 * ⚠️ Always read the generated file before keeping it. The diff turns a rename into ADD + DROP (data
 * lost), misses most type changes on MySQL, and only sees an index's columns and uniqueness.
 */
exposed {
    migrations {
        tablesPackage = "me.nathanfallet.reelay.infrastructure.database.tables"
        // The same major as compose.yaml, so the diff is computed against the server we run.
        testContainersImageName = "mysql:8.4"
        fileDirectory = layout.projectDirectory.dir("src/main/resources/db/migration")
    }
}
