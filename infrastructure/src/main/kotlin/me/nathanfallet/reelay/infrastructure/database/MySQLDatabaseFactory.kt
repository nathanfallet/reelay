package me.nathanfallet.reelay.infrastructure.database

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.opentelemetry.api.OpenTelemetry
import io.opentelemetry.instrumentation.hikaricp.v3_0.HikariTelemetry
import io.opentelemetry.instrumentation.jdbc.datasource.JdbcTelemetry
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.jdbc.Database

/**
 * [DatabaseFactory] for MySQL, backed by a HikariCP connection pool — for when reelay runs against
 * a real server rather than the local file database.
 */
class MySQLDatabaseFactory(
    private val config: DatabaseConfig,
    private val openTelemetry: OpenTelemetry = OpenTelemetry.noop(),
) : DatabaseFactory {

    private val dataSource: HikariDataSource by lazy {
        HikariDataSource(
            HikariConfig().apply {
                poolName = "hikari-${config.name}"
                // UTF-8 is utf8mb4 for the driver: captions and comments are full of emoji.
                jdbcUrl = "jdbc:mysql://${config.host}:${config.port}/${config.name}?characterEncoding=UTF-8"
                driverClassName = "com.mysql.cj.jdbc.Driver"
                username = config.user
                password = config.password
                isAutoCommit = false
                maximumPoolSize = config.maximumPoolSize
                minimumIdle = 1
                validationTimeout = 3_000
                connectionTimeout = 30_000
                idleTimeout = 300_000
                maxLifetime = 1_800_000
                keepaliveTime = 600_000
                leakDetectionThreshold = 60_000
                // Pool metrics: connections in use, pending, and how long a connection takes to get.
                metricsTrackerFactory = HikariTelemetry.create(openTelemetry).createMetricsTrackerFactory()
            }
        )
    }

    // Every statement becomes a span, under the HTTP call or the job that ran it.
    private val db: Database by lazy { Database.connect(JdbcTelemetry.create(openTelemetry).wrap(dataSource)) }

    override fun getDatabase(): Database = db

    override fun migrate() {
        // Some servers (the Bitnami chart among them) default to the 3-byte utf8, which can't store
        // emoji: the database and its tables are moved to utf8mb4, once, before and after migrating.
        utf8mb4 { statement ->
            statement.execute("ALTER DATABASE `${config.name}` CHARACTER SET $CHARSET COLLATE $COLLATION")
        }
        Migrations.migrate(Flyway.configure().dataSource(dataSource))
        utf8mb4 { statement ->
            val tables = statement.executeQuery(
                "SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() " +
                    "AND TABLE_TYPE = 'BASE TABLE' AND TABLE_COLLATION NOT LIKE '$CHARSET%'"
            ).use { rows -> buildList { while (rows.next()) add(rows.getString(1)) } }
            // Foreign keys tie columns of the same charset: lift the checks while every table moves.
            statement.execute("SET FOREIGN_KEY_CHECKS = 0")
            try {
                tables.forEach { statement.execute("ALTER TABLE `$it` CONVERT TO CHARACTER SET $CHARSET COLLATE $COLLATION") }
            } finally {
                statement.execute("SET FOREIGN_KEY_CHECKS = 1")
            }
        }
    }

    private fun utf8mb4(block: (java.sql.Statement) -> Unit) {
        dataSource.connection.use { connection ->
            connection.createStatement().use(block)
            connection.commit()
        }
    }

    override fun isHealthy(): Boolean = !dataSource.isClosed && dataSource.isRunning

    private companion object {
        const val CHARSET = "utf8mb4"
        const val COLLATION = "utf8mb4_unicode_ci"
    }

}
