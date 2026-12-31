# SomiQ Chat API & WebSocket Client Guide

This document describes the implemented Chat REST endpoints and real-time WebSocket protocol in `:chat` (all mounted under `/v1` and protected by JWT authentication).

---

## 1. Authentication

All REST and WebSocket endpoints require a valid **access token** issued by `/auth/verify-otp`, `/auth/complete-signup`, or `/auth/refresh`.

- **REST endpoints:** Pass the token in the HTTP header:
  ```http
  Authorization: Bearer <accessToken>
  ```
- **WebSocket endpoint (`/v1/chat/ws`):**
  - **Mobile / Native / Ktor / OkHttp clients:** Pass `Authorization: Bearer <accessToken>` in the WebSocket handshake request headers.
  - **Browser / Web clients:** Pass the token as a query parameter (browser `WebSocket` API does not support custom headers):
    ```
    wss://<host>/v1/chat/ws?token=<accessToken>
    ```
  - Missing or invalid tokens are rejected with `401 Unauthorized` (or closed with policy violation if user claim is missing).

---

## 2. Data Models

### Enums
- `ConversationType`: `DIRECT` | `GROUP`
- `MessageType`: `TEXT` | `IMAGE` | `FILE` | `AUDIO` | `VIDEO`

### `Conversation`

### `Conversation`
```json
{
  "id": "uuid-string",
  "type": "DIRECT",
  "title": null,
  "createdAt": "2026-12-12T03:00:00Z",
  "updatedAt": "2026-12-12T03:05:00Z",
  "participantIds": ["user-uuid-1", "user-uuid-2"],
  "lastMessage": {
    "id": "msg-uuid",
    "conversationId": "uuid-string",
    "senderId": "user-uuid-1",
    "content": "Hey!",
    "type": "TEXT",
    "createdAt": "2026-12-12T03:05:00Z"
  },
  "unreadCount": 2
}
```

### `Message`
```json
{
  "id": "msg-uuid",
  "conversationId": "conv-uuid",
  "senderId": "user-uuid",
  "content": "Hello!",
  "type": "TEXT",
  "createdAt": "2026-12-12T03:05:00Z",
  "replyToMessageId": "target-msg-uuid",
  "replyTo": {
    "messageId": "target-msg-uuid",
    "senderId": "other-user-uuid",
    "senderName": "Alice",
    "content": "Original text",
    "type": "TEXT",
    "mediaUrl": null,
    "thumbnailUrl": null
  },
  "reactions": [
    {
      "emoji": "❤️",
      "userIds": ["user-uuid-1", "user-uuid-2"]
    }
  ],
  "editedAt": "2026-12-12T03:06:00Z",
  "isDeleted": false,
  "mediaUrl": null,
  "thumbnailUrl": null,
  "mimeType": null,
  "fileSizeBytes": null,
  "durationMs": null,
  "isEncrypted": false,
  "encryptionAlgorithm": "X25519-AES-256-GCM",
  "senderDeviceId": null,
  "senderPublicKey": null,
  "ciphertext": null,
  "nonce": null,
  "recipientKeys": [],
  "mediaNonce": null,
  "mediaSha256": null
}
```
> When `isDeleted` is `true`, `content` is `""`, `reactions` and `recipientKeys` are `[]`, and all ciphertext/media fields are `null`.
> When `isEncrypted` is `true`, `content` is stored as `""` and the server only persists and relays `ciphertext`, `nonce`, and `recipientKeys`.

### Error Response (REST)
```json
{
  "message": "Human-readable error description"
}
```
Common HTTP status codes: `400` (validation / bad cursor / invalid JSON), `401` (unauthorized), `403` (not a conversation participant), `404` (conversation or message not found).

---

## 3. REST Endpoints

### 3.1 Create or Get Direct Conversation
`POST /v1/conversations`

Creates a `GROUP` conversation or creates/returns an existing `DIRECT` conversation between two users. The authenticated caller is automatically included in `participantIds`.

**Request body:**
```json
{
  "type": "DIRECT",
  "title": null,
  "participantIds": ["other-user-uuid"]
}
```
- `type` defaults to `"DIRECT"`.
- `DIRECT` requires **exactly 2 distinct participants** (caller + 1 other user). Calling it again for the same pair returns the existing conversation instead of creating a duplicate.
- `GROUP` requires **at least 2 distinct participants**; `title` is optional.

**Response:** `201 Created` with a `Conversation` object. Online participants also receive a `conversation_created` WebSocket event.

---

### 3.2 List User's Conversations
`GET /v1/conversations?limit=20&after=<cursor>`

Returns conversations the authenticated user participates in, sorted by latest activity (`updatedAt` descending), including `lastMessage` and `unreadCount`.

- `limit` (optional): `1..100` (default `20`).
- `after` (optional): `nextCursor` from the previous response.

**Response:** `200 OK`
```json
{
  "data": [ /* Conversation[] */ ],
  "nextCursor": "last-conversation-id-or-null"
}
```

---

### 3.3 Get Conversation Details
`GET /v1/conversations/{id}`

Returns a single `Conversation` with `participantIds`, `lastMessage`, and `unreadCount` for the caller. Returns `403` if the caller is not a participant, or `404` if not found.

---

### 3.4 Get Messages in a Conversation
`GET /v1/conversations/{conversationId}/messages?limit=20&after=<cursor>`

Returns messages in reverse chronological order (newest first) using cursor pagination.

- `limit` (optional): `1..100` (default `20`).
- `after` (optional): `nextCursor` (`id` of the oldest message from the previous page) to load older history.

**Response:** `200 OK`
```json
{
  "data": [ /* Message[] (newest first) */ ],
  "nextCursor": "oldest-message-id-or-null"
}
```

---

### 3.5 Send Message (REST fallback)
`POST /v1/conversations/{conversationId}/messages`

Persists a new message and **broadcasts `new_message` over WebSocket** to all connected participants (including the sender's active devices).

**Request body:**
```json
{
  "content": "Check out this clip!",
  "type": "VIDEO",
  "replyToMessageId": null,
  "mediaUrl": "/uploads/user-uuid/chat/1700000000000/clip.mp4",
  "thumbnailUrl": "/uploads/user-uuid/chat/1700000000000/thumb.jpg",
  "mimeType": "video/mp4",
  "fileSizeBytes": 12456789,
  "durationMs": 14500
}
```
- `type` defaults to `"TEXT"`. Supported media types: `IMAGE`, `VIDEO`, `AUDIO`, `FILE`.
- `replyToMessageId` is optional; if set, it must reference an existing message in the same conversation.
- For `TEXT`, `content` must not be blank. For media types (`IMAGE`, `VIDEO`, `AUDIO`, `FILE`), either `mediaUrl` or `content` (containing the uploaded path/caption) must be non-blank.
- **Media Upload & Size Limits:** Upload media first via `POST /v1/media/upload?type=chat`:
  - **Images:** max `20 MB` (`20 * 1024 * 1024` bytes)
  - **Audio:** max `25 MB` (`25 * 1024 * 1024` bytes)
  - **Videos:** max **`100 MB`** (`100 * 1024 * 1024` bytes); exceeding this returns `413 Payload Too Large`.
  - Pass the returned relative `/uploads/...` URL as `mediaUrl` (and optional caption in `content`), or in `content`.
  - Reacting (`POST .../reactions` or WS `toggle_reaction`) is supported on `TEXT`, `IMAGE`, `VIDEO`, `AUDIO`, and `FILE` messages alike.

**Response:** `201 Created` with the saved `Message` object.

---

### 3.6 Edit Message
`PATCH /v1/conversations/{conversationId}/messages/{messageId}`

Edits a `TEXT` message owned by the authenticated user (cannot edit deleted or non-text messages) and broadcasts `message_edited` over WebSocket to all conversation participants.

**Request body:**
```json
{
  "content": "Updated text"
}
```

**Response:** `200 OK` with the updated `Message` (with `editedAt` populated). Returns `403` if the caller is not the sender.

---

### 3.7 Delete Message
`DELETE /v1/conversations/{conversationId}/messages/{messageId}`

Soft-deletes a message owned by the authenticated user (`isDeleted = true`, `content = ""`, clears reactions) and broadcasts `message_deleted` over WebSocket to all conversation participants.

**Response:** `200 OK`
```json
{
  "message": "Deleted"
}
```
Returns `403` if the caller is not the sender.

---

### 3.8 Toggle Message Reaction
`POST /v1/conversations/{conversationId}/messages/{messageId}/reactions`

Toggles the caller's emoji reaction on a non-deleted message and broadcasts `message_reaction_updated` over WebSocket to all conversation participants.

**Request body:**
```json
{
  "emoji": "❤️"
}
```

**Response:** `200 OK` with the updated `MessageReaction[]` array for the message:
```json
[
  {
    "emoji": "❤️",
    "userIds": ["user-uuid-1"]
  }
]
```

---

### 3.9 Mark Conversation as Read (REST)
`POST /v1/conversations/{id}/read`

Advances the caller's read cursor up to `messageId` and broadcasts a `read_receipt` event over WebSocket to other participants.

**Request body:**
```json
{
  "messageId": "msg-uuid"
}
```

**Response:** `200 OK`
```json
{
  "message": "Marked as read"
}
```

---

### 3.10 End-to-End Encryption (E2EE) Keys & Private Encrypted Media

SomiQ supports **True End-to-End Encryption** (`X25519-AES-256-GCM`) with gradual rollout (`isEncrypted = true` on E2EE messages; legacy unencrypted messages remain supported during migration). Private keys never leave client devices.

#### Register / Rotate Device Public Key
`PUT /v1/chat/keys`
```json
{
  "deviceId": "ios-device-1",
  "publicKey": "<base64-x25519-public-key>",
  "algorithm": "X25519-AES-256-GCM"
}
```
**Response:** `200 OK` with `DevicePublicKey` (`userId`, `deviceId`, `publicKey`, `algorithm`, `keyVersion`, `updatedAt`).

#### Fetch User Public Keys
- `GET /v1/chat/keys/{userId}` — returns active `DevicePublicKey[]` for `userId`.
- `POST /v1/chat/keys/batch` — body `{"userIds": ["u1", "u2"]}`, returns active `DevicePublicKey[]` for all participants (useful for group chats).
- `DELETE /v1/chat/keys/{deviceId}` — revokes the caller's device key.

#### Upload Encrypted Chat Media (Participant-Only, ≤ 100 MB)
`POST /v1/conversations/{conversationId}/media` (multipart form field `file`)

Encrypt image/video/audio bytes on-device with AES-256-GCM first, then upload the ciphertext blob. Only participants of `conversationId` may upload or download.
**Response:** `201 Created`
```json
{
  "mediaId": "uuid.enc",
  "mediaUrl": "/v1/conversations/{conversationId}/media/uuid.enc",
  "sizeBytes": 123456
}
```

#### Download Encrypted Chat Media (Participant-Only)
`GET /v1/conversations/{conversationId}/media/{mediaId}`

Requires JWT + conversation membership (`403 Forbidden` for non-participants). Returns the encrypted `application/octet-stream` bytes (or a private presigned redirect). Client decrypts locally using the media key + `mediaNonce` carried inside the E2EE message envelope.

#### Sending an E2EE Message (`POST /messages` or WS `send_message`)
Set `isEncrypted: true`, `ciphertext`, `nonce`, `senderDeviceId`, `senderPublicKey`, and `recipientKeys` (one wrapped CEK per recipient device + sender's own devices):
```json
{
  "type": "send_message",
  "conversationId": "conv-uuid",
  "messageType": "IMAGE",
  "isEncrypted": true,
  "encryptionAlgorithm": "X25519-AES-256-GCM",
  "senderDeviceId": "ios-device-1",
  "senderPublicKey": "<base64-x25519-public-key>",
  "ciphertext": "<base64-aes-gcm-ciphertext>",
  "nonce": "<base64-12-byte-iv>",
  "mediaUrl": "/v1/conversations/conv-uuid/media/uuid.enc",
  "mediaNonce": "<base64-12-byte-media-iv>",
  "mediaSha256": "<hex-or-b64-sha256>",
  "recipientKeys": [
    {
      "recipientUserId": "receiver-uuid",
      "recipientDeviceId": "android-device-1",
      "wrappedKey": "<base64-wrapped-cek>",
      "ephemeralPublicKey": "<base64-ephemeral-x25519-pub>",
      "keyNonce": "<base64-12-byte-key-iv>"
    }
  ]
}
```

---

## 4. Real-Time WebSocket Protocol

**Endpoint:** `ws://<host>/v1/chat/ws` (or `wss://<host>/v1/chat/ws` in production)  
**Frame format:** JSON text frames (`kotlinx.serialization` polymorphic discriminator `"type"`).  
**Keepalive:** Server WebSocket ping period is `15s` with `30s` timeout. Application-level `ping`/`pong` JSON messages are also supported.

### 4.1 Client → Server Commands (`SocketCommand`)

#### Send a Message
> Note: The enum field is named `messageType` (not `type`, which is reserved for the event discriminator).
```json
{
  "type": "send_message",
  "conversationId": "conv-uuid",
  "content": "Hey there!",
  "messageType": "TEXT",
  "clientMessageId": "local-temp-id-123",
  "replyToMessageId": "target-msg-uuid",
  "mediaUrl": null,
  "thumbnailUrl": null,
  "mimeType": null,
  "fileSizeBytes": null,
  "durationMs": null
}
```
- `messageType` is optional (defaults to `"TEXT"`). Supports `TEXT`, `IMAGE`, `VIDEO`, `AUDIO`, `FILE`.
- `clientMessageId` is optional; echoed back in `new_message` so your client can reconcile optimistic UI messages with the persisted server `Message`.
- `replyToMessageId` is optional; attaches `replyTo` preview when referencing a message in the same conversation.
- `mediaUrl`, `thumbnailUrl`, `mimeType`, `fileSizeBytes`, `durationMs` are optional; for `VIDEO`, `fileSizeBytes` must not exceed `100 MB`.

#### Edit a Message
```json
{
  "type": "edit_message",
  "conversationId": "conv-uuid",
  "messageId": "msg-uuid",
  "content": "Updated text"
}
```

#### Delete a Message
```json
{
  "type": "delete_message",
  "conversationId": "conv-uuid",
  "messageId": "msg-uuid"
}
```

#### Toggle a Reaction
```json
{
  "type": "toggle_reaction",
  "conversationId": "conv-uuid",
  "messageId": "msg-uuid",
  "emoji": "❤️"
}
```

#### Typing Indicator
```json
{
  "type": "typing",
  "conversationId": "conv-uuid",
  "isTyping": true
}
```
- `isTyping` is optional (defaults to `true`). Broadcast only to other participants in the conversation.

#### Mark as Read
```json
{
  "type": "mark_as_read",
  "conversationId": "conv-uuid",
  "messageId": "msg-uuid"
}
```

#### Ping
```json
{
  "type": "ping"
}
```

---

### 4.2 Server → Client Events (`SocketEvent`)

#### Connected (sent immediately after handshake)
```json
{
  "type": "connected",
  "userId": "authenticated-user-uuid"
}
```

#### New Message (sent to all participants, including sender)
```json
{
  "type": "new_message",
  "message": {
    "id": "server-msg-uuid",
    "conversationId": "conv-uuid",
    "senderId": "sender-uuid",
    "content": "Hey there!",
    "type": "TEXT",
    "createdAt": "2026-12-12T03:05:00Z",
    "replyToMessageId": null,
    "replyTo": null,
    "reactions": [],
    "editedAt": null,
    "isDeleted": false
  },
  "clientMessageId": "local-temp-id-123"
}
```

#### Message Edited
```json
{
  "type": "message_edited",
  "message": { /* updated Message with editedAt */ }
}
```

#### Message Deleted
```json
{
  "type": "message_deleted",
  "conversationId": "conv-uuid",
  "messageId": "msg-uuid"
}
```

#### Message Reaction Updated
```json
{
  "type": "message_reaction_updated",
  "conversationId": "conv-uuid",
  "messageId": "msg-uuid",
  "reactions": [
    {
      "emoji": "❤️",
      "userIds": ["user-uuid-1"]
    }
  ]
}
```

#### Typing
```json
{
  "type": "typing",
  "userId": "sender-uuid",
  "conversationId": "conv-uuid",
  "isTyping": true
}
```

#### Read Receipt
```json
{
  "type": "read_receipt",
  "userId": "reader-uuid",
  "conversationId": "conv-uuid",
  "messageId": "msg-uuid"
}
```

#### Conversation Created
```json
{
  "type": "conversation_created",
  "conversation": { /* Conversation object */ }
}
```

#### Pong
```json
{
  "type": "pong",
  "timestamp": 1700000000123
}
```

#### Error (malformed payload or business rule failure; does not close socket)
```json
{
  "type": "error",
  "code": "VALIDATION_ERROR",
  "message": "Message content cannot be blank"
}
```
Possible `code` values:
- `INVALID_PAYLOAD` — malformed JSON or unknown `"type"`
- `VALIDATION_ERROR` — invalid fields or blank content
- `FORBIDDEN` — caller is not a participant in `conversationId`
- `NOT_FOUND` — conversation or message does not exist
- `INTERNAL_ERROR` — unexpected server error

---

## 5. How to Integrate in Your Client App

### Recommended Client Flow
1. **Load inbox:** Call `GET /v1/conversations` on app launch / chat tab open.
2. **Open WebSocket:** Connect to `/v1/chat/ws` once authenticated and wait for `{"type":"connected"}`.
3. **Open a chat thread:**
   - Start a DM using `POST /v1/conversations` with `participantIds: [targetUserId]` (safe to call repeatedly — direct chats are deduplicated).
   - Fetch recent history with `GET /v1/conversations/{id}/messages?limit=20`. Paginate older messages using `after=<nextCursor>`.
4. **Send messages:**
   - Insert an optimistic local message with a temporary `clientMessageId` (UUID).
   - Send `{"type":"send_message", ..., "clientMessageId": "..."}` over the WebSocket.
   - When `{"type":"new_message"}` arrives with matching `clientMessageId`, replace the optimistic message with the canonical `message` from the server.
   - (Optional fallback) If the socket is offline, call `POST /v1/conversations/{id}/messages`.
5. **Typing & Read Receipts:**
   - Throttle `{"type":"typing","conversationId":"...","isTyping":true}` while the user types, and send `isTyping:false` on blur/send.
   - When the user views incoming messages, send `{"type":"mark_as_read","conversationId":"...","messageId":"<latestMsgId>"}`.
6. **Reconnect & Resync:**
   - On disconnect/network change, reconnect with exponential backoff (refresh the access token via `/auth/refresh` first if expired).
   - After reconnecting, call `GET /v1/conversations` (and `GET /v1/conversations/{id}/messages` for any active chat) to catch messages missed while offline.

### Example: Kotlin Multiplatform / Android (Ktor Client)
```kotlin
val client = HttpClient(CIO) {
    install(WebSockets)
}

suspend fun connectChat(baseUrl: String, accessToken: String) {
    client.webSocket("$baseUrl/v1/chat/ws", request = {
        header(HttpHeaders.Authorization, "Bearer $accessToken")
    }) {
        // Send a message
        send(Frame.Text("""
            {"type":"send_message","conversationId":"$convId","content":"Hi!","messageType":"TEXT","clientMessageId":"tmp-1"}
        """.trimIndent()))

        // Receive events
        for (frame in incoming) {
            if (frame is Frame.Text) {
                val payload = frame.readText()
                // Parse SocketEvent by "type": connected, new_message, typing, read_receipt, conversation_created, pong, error
            }
        }
    }
}
```

### Example: JavaScript / TypeScript (Browser WebSocket)
```ts
const ws = new WebSocket(`wss://your-host/v1/chat/ws?token=${encodeURIComponent(accessToken)}`);

ws.onmessage = (event) => {
  const data = JSON.parse(event.data);
  switch (data.type) {
    case "connected":
      console.log("Connected as", data.userId);
      break;
    case "new_message":
      // Reconcile optimistic message if data.clientMessageId matches
      handleNewMessage(data.message, data.clientMessageId);
      break;
    case "typing":
      showTyping(data.conversationId, data.userId, data.isTyping);
      break;
    case "read_receipt":
      markReadInUi(data.conversationId, data.userId, data.messageId);
      break;
    case "conversation_created":
      prependConversation(data.conversation);
      break;
    case "error":
      console.warn(data.code, data.message);
      break;
  }
};

function sendMessage(conversationId: string, content: string, clientMessageId: string) {
  ws.send(JSON.stringify({
    type: "send_message",
    conversationId,
    content,
    messageType: "TEXT",
    clientMessageId,
  }));
}
```
