package com.ranjan.core.di

import com.ranjan.core.config.AppConfig
import com.ranjan.core.config.StorageConfig
import com.ranjan.core.storage.MediaStorageService
import com.ranjan.core.storage.gcs.GcsClientFactory
import com.ranjan.core.storage.gcs.GcsMediaStorageService
import com.ranjan.core.storage.local.LocalMediaStorageService
import com.ranjan.core.storage.stratus.StratusClientFactory
import com.ranjan.core.storage.stratus.StratusMediaStorageService
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.HttpTimeout
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.dsl.onClose

private val StorageHttpClient = named("storage")
val ChatMediaStorageQualifier = named("chat-media")
private const val CHAT_UPLOADS_DIR = "chat-uploads"

val storageModule = module {
    single<StorageConfig> { get<AppConfig>().storage }

    single<HttpClient>(StorageHttpClient) {
        HttpClient(CIO) {
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 30_000
                requestTimeoutMillis = 60_000
            }
        }
    } onClose { it?.close() }

    single<MediaStorageService> {
        when (val config = get<StorageConfig>()) {
            is StorageConfig.Stratus -> StratusMediaStorageService(
                stratusClient = StratusClientFactory.create(config, get(StorageHttpClient))
            )

            is StorageConfig.Gcs -> GcsMediaStorageService(
                bucketName = config.bucket,
                storage = GcsClientFactory.create(config)
            )

            StorageConfig.Local -> LocalMediaStorageService()
        }
    }

    single<MediaStorageService>(ChatMediaStorageQualifier) {
        when (get<StorageConfig>()) {
            StorageConfig.Local -> LocalMediaStorageService(uploadsDir = CHAT_UPLOADS_DIR)
            is StorageConfig.Stratus,
            is StorageConfig.Gcs -> get<MediaStorageService>()
        }
    }
}
