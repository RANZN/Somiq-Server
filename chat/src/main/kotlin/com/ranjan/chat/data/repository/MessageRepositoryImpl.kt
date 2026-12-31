package com.ranjan.chat.data.repository

import com.ranjan.chat.data.datasource.MessageDataSource
import com.ranjan.chat.domain.model.ChatPage
import com.ranjan.chat.domain.model.Message
import com.ranjan.chat.domain.repository.EditMessageParams
import com.ranjan.chat.domain.repository.MessageRepository
import com.ranjan.chat.domain.repository.SaveMessageParams

class MessageRepositoryImpl(
    private val messageDataSource: MessageDataSource
) : MessageRepository {

    override suspend fun saveMessage(params: SaveMessageParams): Result<Message> = runSafely {
        messageDataSource.saveMessage(params)
    }

    override suspend fun getMessages(
        conversationId: String,
        limit: Int,
        beforeCursor: String?
    ): Result<ChatPage<Message>> = runSafely {
        messageDataSource.getMessages(conversationId, limit, beforeCursor)
    }

    override suspend fun editMessage(params: EditMessageParams): Result<Message> = runSafely {
        messageDataSource.editMessage(params)
    }

    override suspend fun deleteMessage(
        conversationId: String,
        messageId: String,
        userId: String
    ): Result<Unit> = runSafely {
        messageDataSource.deleteMessage(conversationId, messageId, userId)
    }

    override suspend fun markAsRead(
        conversationId: String,
        userId: String,
        messageId: String
    ): Result<Unit> = runSafely {
        messageDataSource.markAsRead(conversationId, userId, messageId)
    }
}
