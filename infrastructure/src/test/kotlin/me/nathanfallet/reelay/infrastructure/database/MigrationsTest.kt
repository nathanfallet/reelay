package me.nathanfallet.reelay.infrastructure.database

import me.nathanfallet.reelay.infrastructure.database.tables.*
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.migration.jdbc.MigrationUtils
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.testcontainers.DockerClientFactory
import org.testcontainers.mysql.MySQLContainer
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The migrations are the schema; the Exposed tables only describe it. These replay the scripts and
 * fail when the code expects something no migration creates — the table or column added in Kotlin
 * and forgotten in `db/migration`.
 *
 * The diff runs on a real MySQL (Testcontainers, skipped without Docker): on H2 it reports every
 * timestamp and quoted column as changed, so H2 is only checked for running the scripts at all.
 */
class MigrationsTest {

    // Every table in `database.tables` — a new one belongs here too.
    private val tables = arrayOf(
        Accounts,
        AccountSnapshots,
        Alerts,
        CommentReplies,
        Comments,
        CommentTriggers,
        MediaAssets,
        MetricSnapshots,
        OAuthStates,
        PostMedia,
        Posts,
        Publications,
        RetentionCurves,
        Settings,
        TriggerDeliveries,
        WatchedAccountReadings,
        WatchedAccounts,
        WatchedVideoReadings,
        WatchedVideos,
    )

    @Test
    fun migrationsMatchTheTables() {
        val factory = mysql("fresh")
        factory.migrate()

        assertEquals(emptyList(), missingStatements(factory), "the tables expect a schema no migration creates")
    }

    @Test
    fun aThreeByteUtf8DatabaseIsMovedToUtf8mb4() {
        // As the Bitnami chart sets it up: utf8 (3 bytes), with the tables already created.
        val factory = mysql("legacy", charset = "utf8mb3 COLLATE utf8mb3_general_ci")
        Migrations.migrate(Flyway.configure().dataSource(url("legacy"), container.username, container.password))

        factory.migrate()
        // A second boot finds nothing to convert.
        factory.migrate()

        DriverManager.getConnection(url("legacy"), container.username, container.password).use { connection ->
            val collations = connection.createStatement().executeQuery(
                "SELECT DISTINCT TABLE_COLLATION FROM information_schema.TABLES WHERE TABLE_SCHEMA = 'legacy'"
            ).use { rows -> buildList { while (rows.next()) add(rows.getString(1)) } }
            assertEquals(listOf("utf8mb4_unicode_ci"), collations)
        }
        transaction(factory.getDatabase()) {
            val id = Posts.insertAndGetId {
                it[caption] = "Bowl 🥗 du midi 💪"
                it[hashtags] = "[]"
                it[postOptions] = "{}"
                it[createdAt] = kotlin.time.Clock.System.now()
                it[updatedAt] = kotlin.time.Clock.System.now()
            }
            assertEquals("Bowl 🥗 du midi 💪", Posts.selectAll().where { Posts.id eq id }.single()[Posts.caption])
        }
        assertEquals(emptyList(), missingStatements(factory), "the converted schema still matches the tables")
    }

    @Test
    fun migrationsRunOnH2() {
        val factory = H2DatabaseFactory(DatabaseConfig(protocol = "h2", name = "migrations-test"))
        factory.migrate()
        // A second boot finds nothing pending.
        factory.migrate()
    }

    private fun missingStatements(factory: DatabaseFactory): List<String> =
        transaction(factory.getDatabase()) {
            MigrationUtils.statementsRequiredForDatabaseMigration(*tables, withLogs = false)
        }

    /** A new, empty database on the shared MySQL container. */
    private fun mysql(name: String, charset: String? = null): DatabaseFactory {
        assumeTrue(DockerClientFactory.instance().isDockerAvailable, "Docker is needed for the MySQL checks")
        DriverManager.getConnection(container.jdbcUrl, container.username, container.password).use {
            it.createStatement().execute("CREATE DATABASE `$name`" + charset?.let { c -> " CHARACTER SET $c" }.orEmpty())
        }
        return MySQLDatabaseFactory(
            DatabaseConfig(
                protocol = "mysql",
                name = name,
                host = container.host,
                port = container.firstMappedPort,
                user = container.username,
                password = container.password,
                maximumPoolSize = 2,
            )
        )
    }

    private fun url(name: String) = "jdbc:mysql://${container.host}:${container.firstMappedPort}/$name"

    companion object {

        // The same major as compose.yaml and the generateMigrations task.
        private val container: MySQLContainer by lazy {
            MySQLContainer("mysql:8.4").withUsername("root").withPassword("root").apply { start() }
        }

    }

}
