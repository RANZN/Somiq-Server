package com.ranjan.chat.di

import com.ranjan.chat.api.ChatKeyController
import com.ranjan.chat.api.ChatMediaController
import com.ranjan.chat.api.ConversationController
import com.ranjan.chat.api.MessageController
import com.ranjan.chat.data.datasource.ChatKeyDataSource
import com.ranjan.chat.data.datasource.ConversationDataSource
import com.ranjan.chat.data.datasource.MessageDataSource
import com.ranjan.chat.data.datasource.MessageHydrator
import com.ranjan.chat.data.datasource.MessageReactionDataSource
import com.ranjan.chat.data.repository.ChatKeyRepositoryImpl
import com.ranjan.chat.data.repository.ConversationRepositoryImpl
import com.ranjan.chat.data.repository.MessageReactionRepositoryImpl
import com.ranjan.chat.data.repository.MessageRepositoryImpl
import com.ranjan.chat.data.repository.StorageBackedChatMediaStore
import com.ranjan.chat.domain.repository.ChatKeyRepository
import com.ranjan.chat.domain.repository.ChatMediaStore
import com.ranjan.chat.domain.repository.ConversationRepository
import com.ranjan.chat.domain.repository.MessageReactionRepository
import com.ranjan.chat.domain.repository.MessageRepository
import com.ranjan.chat.domain.service.ChatEventPublisher
import com.ranjan.chat.domain.usecase.CreateConversationUseCase
import com.ranjan.chat.domain.usecase.DeleteMessageUseCase
import com.ranjan.chat.domain.usecase.DownloadEncryptedChatMediaUseCase
import com.ranjan.chat.domain.usecase.EditMessageUseCase
import com.ranjan.chat.domain.usecase.GetConversationUseCase
import com.ranjan.chat.domain.usecase.GetConversationsUseCase
import com.ranjan.chat.domain.usecase.GetMessagesUseCase
import com.ranjan.chat.domain.usecase.GetUserPublicKeysUseCase
import com.ranjan.chat.domain.usecase.MarkAsReadUseCase
import com.ranjan.chat.domain.usecase.RegisterPublicKeyUseCase
import com.ranjan.chat.domain.usecase.RevokePublicKeyUseCase
import com.ranjan.chat.domain.usecase.SendMessageUseCase
import com.ranjan.chat.domain.usecase.SendTypingUseCase
import com.ranjan.chat.domain.usecase.ToggleReactionUseCase
import com.ranjan.chat.domain.usecase.UploadEncryptedChatMediaUseCase
import com.ranjan.chat.websocket.ChatConnectionManager
import com.ranjan.chat.websocket.ChatSessionRegistry
import com.ranjan.chat.websocket.SocketCommandDispatcher
import com.ranjan.chat.websocket.WebSocketChatEventPublisher
import com.ranjan.chat.websocket.handler.DeleteMessageCommandHandler
import com.ranjan.chat.websocket.handler.EditMessageCommandHandler
import com.ranjan.chat.websocket.handler.MarkAsReadCommandHandler
import com.ranjan.chat.websocket.handler.PingCommandHandler
import com.ranjan.chat.websocket.handler.SendMessageCommandHandler
import com.ranjan.chat.websocket.handler.ToggleReactionCommandHandler
import com.ranjan.chat.websocket.handler.TypingCommandHandler
import com.ranjan.core.di.ChatMediaStorageQualifier
import com.ranjan.core.storage.MediaStorageService
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

val chatModule = module {
    // DataSources
    single { MessageHydrator(getOrNull()) }
    singleOf(::ConversationDataSource)
    singleOf(::MessageDataSource)
    singleOf(::MessageReactionDataSource)
    singleOf(::ChatKeyDataSource)

    // Repositories & Media Store
    singleOf(::ConversationRepositoryImpl) { bind<ConversationRepository>() }
    singleOf(::MessageRepositoryImpl) { bind<MessageRepository>() }
    singleOf(::MessageReactionRepositoryImpl) { bind<MessageReactionRepository>() }
    singleOf(::ChatKeyRepositoryImpl) { bind<ChatKeyRepository>() }
    single<ChatMediaStore> {
        val storage = getOrNull<MediaStorageService>(ChatMediaStorageQualifier) ?: get<MediaStorageService>()
        StorageBackedChatMediaStore(storage)
    }

    // WebSocket & Realtime Publishing
    singleOf(::ChatConnectionManager) { bind<ChatSessionRegistry>() }
    singleOf(::WebSocketChatEventPublisher) { bind<ChatEventPublisher>() }

    // UseCases
    factoryOf(::CreateConversationUseCase)
    factoryOf(::GetConversationsUseCase)
    factoryOf(::GetConversationUseCase)
    factoryOf(::SendMessageUseCase)
    factoryOf(::EditMessageUseCase)
    factoryOf(::DeleteMessageUseCase)
    factoryOf(::ToggleReactionUseCase)
    factoryOf(::GetMessagesUseCase)
    factoryOf(::MarkAsReadUseCase)
    factoryOf(::SendTypingUseCase)
    factoryOf(::RegisterPublicKeyUseCase)
    factoryOf(::GetUserPublicKeysUseCase)
    factoryOf(::RevokePublicKeyUseCase)
    factoryOf(::UploadEncryptedChatMediaUseCase)
    factoryOf(::DownloadEncryptedChatMediaUseCase)

    // WebSocket Command Handlers & Dispatcher
    singleOf(::PingCommandHandler)
    singleOf(::SendMessageCommandHandler)
    singleOf(::EditMessageCommandHandler)
    singleOf(::DeleteMessageCommandHandler)
    singleOf(::ToggleReactionCommandHandler)
    singleOf(::TypingCommandHandler)
    singleOf(::MarkAsReadCommandHandler)
    single {
        SocketCommandDispatcher(
            listOf(
                get<PingCommandHandler>(),
                get<SendMessageCommandHandler>(),
                get<EditMessageCommandHandler>(),
                get<DeleteMessageCommandHandler>(),
                get<ToggleReactionCommandHandler>(),
                get<TypingCommandHandler>(),
                get<MarkAsReadCommandHandler>()
            )
        )
    }

    // Controllers
    singleOf(::ConversationController)
    singleOf(::MessageController)
    singleOf(::ChatKeyController)
    singleOf(::ChatMediaController)
}
