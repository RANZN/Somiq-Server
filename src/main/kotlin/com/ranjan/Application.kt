package com.ranjan

import com.ranjan.chat.di.chatModule
import com.ranjan.core.config.AppConfig
import com.ranjan.core.di.configModule
import com.ranjan.core.di.coreModule
import com.ranjan.core.plugin.configureCORS
import com.ranjan.core.plugin.configureExceptionHandling
import com.ranjan.core.plugin.configureSecurity
import com.ranjan.core.plugin.configureSerialization
import com.ranjan.core.plugin.configureWebSockets
import com.ranjan.data.di.dataModule
import com.ranjan.data.sources.db.SchemaInitializer
import com.ranjan.domain.di.domainModule
import com.ranjan.server.configureRoutes
import com.ranjan.server.di.appModule
import io.ktor.server.application.*
import io.ktor.server.netty.EngineMain
import org.jetbrains.exposed.sql.Database
import org.koin.ktor.ext.inject
import org.koin.ktor.plugin.Koin

fun main(args: Array<String>) {
    EngineMain.main(args)
}

@Suppress("unused")
fun Application.module() {
    val config = AppConfig.from(environment.config)
    configureKoin(config)
    configureDatabase()
    configureSerialization()
    configureWebSockets()
    configureSecurity(config.jwt)
    configureRoutes()
    configureExceptionHandling()
    configureCORS(config.env, config.cors)
}

fun Application.configureKoin(config: AppConfig) {
    install(Koin) {
        printLogger()
        modules(configModule(config), coreModule, dataModule, domainModule, chatModule, appModule)
    }
}

fun Application.configureDatabase() {
    val database: Database by inject()
    SchemaInitializer.init(database)
}