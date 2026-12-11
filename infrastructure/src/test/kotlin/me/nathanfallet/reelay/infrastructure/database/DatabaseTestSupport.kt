package me.nathanfallet.reelay.infrastructure.database

import kotlin.uuid.Uuid

/** A fresh in-memory H2 with every migration applied: one per test class, isolated by name. */
fun migratedH2(): TransactionManager {
    val factory = H2DatabaseFactory(DatabaseConfig(protocol = "h2", name = "test-${Uuid.random()}"))
    factory.migrate()
    return TransactionManagerImpl(factory)
}
