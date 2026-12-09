package com.ranjan.core.storage.stratus

import com.ranjan.core.config.StorageConfig
import io.ktor.client.HttpClient

object StratusClientFactory {

    fun create(config: StorageConfig.Stratus, httpClient: HttpClient): StratusClient {
        val endpoint = StratusEndpoint.from(config)
        return StratusClient(
            httpClient = httpClient,
            endpoint = endpoint,
            tokenProvider = ZohoTokenProvider(httpClient, config.oauth),
            projectResolver = CatalystProjectResolver(httpClient, endpoint, config.projectId)
        )
    }
}
