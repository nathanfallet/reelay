package me.nathanfallet.reelay.infrastructure.database

import kotlin.uuid.Uuid

/** A fresh in-memory H2 with every migration applied: one per test class, isolated by name. */
fun migratedH2(): TransactionManager {
    val factory = H2DatabaseFactory(DatabaseConfig(protocol = "h2", name = "test-${Uuid.random()}"))
    factory.migrate()
    return TransactionManagerImpl(factory)
}

/**
 * A new database on a shared MySQL container (Testcontainers; the test is skipped without Docker),
 * created in the 3-byte utf8 the Bitnami chart uses, then migrated as reelay does at boot.
 */
fun migratedMySQL(): TransactionManager {
    org.junit.jupiter.api.Assumptions.assumeTrue(
        org.testcontainers.DockerClientFactory.instance().isDockerAvailable, "Docker is needed for the MySQL checks",
    )
    val name = "test_" + Uuid.random().toHexString().take(12)
    java.sql.DriverManager.getConnection(SharedMySQL.container.jdbcUrl, "root", "root").use {
        it.createStatement().execute("CREATE DATABASE `$name` CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci")
    }
    val factory = MySQLDatabaseFactory(
        DatabaseConfig(
            protocol = "mysql", name = name, host = SharedMySQL.container.host,
            port = SharedMySQL.container.firstMappedPort, user = "root", password = "root", maximumPoolSize = 2,
        )
    )
    factory.migrate()
    return TransactionManagerImpl(factory)
}

object SharedMySQL {
    // The same major as compose.yaml and the generateMigrations task.
    val container: org.testcontainers.mysql.MySQLContainer by lazy {
        org.testcontainers.mysql.MySQLContainer("mysql:8.4").withUsername("root").withPassword("root").apply { start() }
    }
}
