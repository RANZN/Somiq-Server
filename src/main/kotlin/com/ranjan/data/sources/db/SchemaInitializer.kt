package com.ranjan.data.sources.db

import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction

object SchemaInitializer {
    /**
     * Creates missing core tables without inspecting existing columns, and migrates
     * chat schema tables/columns so existing dev databases stay up to date.
     */
    fun init(database: Database) {
        transaction(database) {
            SchemaUtils.create(*CoreSchemaTables.toTypedArray())
            @Suppress("DEPRECATION")
            SchemaUtils.createMissingTablesAndColumns(*MigratableSchemaTables.toTypedArray())
        }
    }
}
