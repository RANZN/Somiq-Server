package com.ranjan.chat.websocket.handler

import com.ranjan.chat.domain.usecase.DeleteMessageUseCase
import com.ranjan.chat.domain.usecase.EditMessageUseCase
import com.ranjan.chat.domain.usecase.MarkAsReadUseCase
import com.ranjan.chat.domain.usecase.SendMessageUseCase
import com.ranjan.chat.domain.usecase.SendTypingUseCase
import com.ranjan.chat.domain.usecase.ToggleReactionUseCase
import com.ranjan.chat.websocket.ChatConnection
import com.ranjan.chat.websocket.SocketCommand
import com.ranjan.chat.websocket.SocketEvent
import com.ranjan.core.util.TimeProvider

class PingCommandHandler(
    private val timeProvider: TimeProvider
) : SocketCommandHandler<SocketCommand.Ping> {
    override val commandType = SocketCommand.Ping::class

    override suspend fun handle(connection: ChatConnection, command: SocketCommand.Ping) {
        connection.send(SocketEvent.Pong(timeProvider.nowMillis()))
    }
}

class SendMessageCommandHandler(
    private val sendMessageUseCase: SendMessageUseCase
) : SocketCommandHandler<SocketCommand.SendMessage> {
    override val commandType = SocketCommand.SendMessage::class

    override suspend fun handle(connection: ChatConnection, command: SocketCommand.SendMessage) {
        sendMessageUseCase.execute(
            conversationId = command.conversationId,
            senderId = connection.userId,
            content = command.content,
            type = command.messageType,
            replyToMessageId = command.replyToMessageId,
            clientMessageId = command.clientMessageId,
            mediaUrl = command.mediaUrl,
            thumbnailUrl = command.thumbnailUrl,
            mimeType = command.mimeType,
            fileSizeBytes = command.fileSizeBytes,
            durationMs = command.durationMs,
            isEncrypted = command.isEncrypted,
            encryptionAlgorithm = command.encryptionAlgorithm,
            senderDeviceId = command.senderDeviceId,
            senderPublicKey = command.senderPublicKey,
            ciphertext = command.ciphertext,
            nonce = command.nonce,
            recipientKeys = command.recipientKeys,
            mediaNonce = command.mediaNonce,
            mediaSha256 = command.mediaSha256
        ).getOrThrow()
    }
}

class EditMessageCommandHandler(
    private val editMessageUseCase: EditMessageUseCase
) : SocketCommandHandler<SocketCommand.EditMessage> {
    override val commandType = SocketCommand.EditMessage::class

    override suspend fun handle(connection: ChatConnection, command: SocketCommand.EditMessage) {
        editMessageUseCase.execute(
            conversationId = command.conversationId,
            messageId = command.messageId,
            userId = connection.userId,
            content = command.content,
            isEncrypted = command.isEncrypted,
            encryptionAlgorithm = command.encryptionAlgorithm,
            senderDeviceId = command.senderDeviceId,
            senderPublicKey = command.senderPublicKey,
            ciphertext = command.ciphertext,
            nonce = command.nonce,
            recipientKeys = command.recipientKeys
        ).getOrThrow()
    }
}

class DeleteMessageCommandHandler(
    private val deleteMessageUseCase: DeleteMessageUseCase
) : SocketCommandHandler<SocketCommand.DeleteMessage> {
    override val commandType = SocketCommand.DeleteMessage::class

    override suspend fun handle(connection: ChatConnection, command: SocketCommand.DeleteMessage) {
        deleteMessageUseCase.execute(
            conversationId = command.conversationId,
            messageId = command.messageId,
            userId = connection.userId
        ).getOrThrow()
    }
}

class ToggleReactionCommandHandler(
    private val toggleReactionUseCase: ToggleReactionUseCase
) : SocketCommandHandler<SocketCommand.ToggleReaction> {
    override val commandType = SocketCommand.ToggleReaction::class

    override suspend fun handle(connection: ChatConnection, command: SocketCommand.ToggleReaction) {
        toggleReactionUseCase.execute(
            conversationId = command.conversationId,
            messageId = command.messageId,
            userId = connection.userId,
            emoji = command.emoji
        ).getOrThrow()
    }
}

class TypingCommandHandler(
    private val sendTypingUseCase: SendTypingUseCase
) : SocketCommandHandler<SocketCommand.Typing> {
    override val commandType = SocketCommand.Typing::class

    override suspend fun handle(connection: ChatConnection, command: SocketCommand.Typing) {
        sendTypingUseCase.execute(
            conversationId = command.conversationId,
            userId = connection.userId,
            isTyping = command.isTyping
        ).getOrThrow()
    }
}

class MarkAsReadCommandHandler(
    private val markAsReadUseCase: MarkAsReadUseCase
) : SocketCommandHandler<SocketCommand.MarkAsRead> {
    override val commandType = SocketCommand.MarkAsRead::class

    override suspend fun handle(connection: ChatConnection, command: SocketCommand.MarkAsRead) {
        markAsReadUseCase.execute(
            conversationId = command.conversationId,
            userId = connection.userId,
            messageId = command.messageId
        ).getOrThrow()
    }
}
