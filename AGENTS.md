# AI Agent Engineering Guidelines (SomiQ-Server)

Every change in this repository **must** follow **Clean Architecture** and **SOLID** principles. Read [`.docs/ARCHITECTURE.md`](.docs/ARCHITECTURE.md) alongside this guide before adding or modifying features.

---

## 1. Clean Architecture & Module Boundaries

### Gradle Modules & Allowed Dependencies
```
Root (:)  ──▶ :chat  ──▶ :core
   │                       ▲
   └───────────────────────┘
```
- **`:core`** (`com.ranjan.core`): Shared infrastructure (`config`, `db`, `storage`, `plugin`, `exception`, `model`, `util`). Must remain feature-agnostic.
- **`:chat`** (`com.ranjan.chat`): Feature module depending only on `:core`. **Never** import `com.ranjan.data.*`, `com.ranjan.domain.*`, or `com.ranjan.server.*` into `:chat`; bridge across modules via domain interfaces (e.g., `ChatUserLookup` implemented in root `data`).
- **Root (`:`)**: Layered as **`server` → `domain` ← `data`**.

### Strict Layer Responsibilities
1. **Transport / API (`server/`, `chat/api/`, `chat/websocket/`)**
   - **Routes (`*Routes.kt`)**: Only declare HTTP/WebSocket paths, `authenticate(...)` blocks, and delegate immediately to a Controller or Dispatcher. Never put business logic, SQL, or use-case orchestration inside route lambdas.
   - **Controllers (`*Controller.kt`)**: Only extract parameters/headers/body from `ApplicationCall`, invoke UseCases, and map `Result` / exceptions to HTTP responses.
   - **WebSocket Handlers (`SocketCommandHandler<T>`)**: Parse/route socket frames and delegate to UseCases; never contain persistence or cross-participant broadcast loops.
2. **Domain (`domain/`, `chat/domain/`)**
   - **Pure Kotlin**: Zero imports from Ktor (`io.ktor.*`), Exposed (`org.jetbrains.exposed.*`), or concrete storage/DB clients.
   - **Models & DTOs**: Domain entities, enums, and `@Serializable` request/response models.
   - **Repository & Service Interfaces**: Define contracts owned by the domain (`ConversationRepository`, `MessageRepository`, `ChatEventPublisher`, `ChatUserLookup`).
   - **UseCases**: One class per user action (`SendMessageUseCase`, `EditMessageUseCase`, `UploadMediaUseCase`, etc.). Perform domain validation, enforce access rules, coordinate repositories, and emit domain events via domain interfaces.
3. **Data (`data/`, `chat/data/`)**
   - **Entities (`*Table`)**: Exposed table definitions (`ChatTables`, `AllTables`).
   - **DataSources & Hydrators**: Execute Exposed transactions (`database.dbQuery { ... }`) and map rows to domain models. Share hydration helpers (e.g., `MessageHydrator`) rather than duplicating query/mapping logic.
   - **Repository Implementations**: Implement domain repository interfaces, wrap failures consistently (`runSafely` preserving `CancellationException`), and keep core exceptions (`ResourceNotFoundException`, `ForbiddenException`, `ValidationException`) intact.

---

## 2. SOLID Principles (Mandatory Rules)

### S — Single Responsibility Principle (SRP)
- Keep routes, controllers, use cases, data sources, hydrators, and transport handlers strictly single-purpose.
- Do not mix HTTP multipart parsing, size-limit enforcement, and path routing in one method; place path rules in `MediaUploadPaths`, size/type policies in `MediaUploadPolicy` / `SizeLimitedInputStream`, and orchestration in `UploadMediaUseCase`.
- Never duplicate validation, row lookup, or hydration across files—extract shared internal helpers (`requireParticipantConversation`, `requireMessageRow`, `MessageHydrator`, `runUseCase`, `runSafely`).

### O — Open/Closed Principle (OCP)
- Extend behavior by adding new implementations rather than editing large `when` / `if-else` switches.
- **WebSocket commands**: Add new commands by implementing `SocketCommandHandler<T : SocketCommand>` and registering it in `chatModule`, not by adding branches to a central `when`.
- **Media policies / storage**: Add new media categories or storage providers via policy tables (`MediaUploadPolicy`) and `MediaStorageService` implementations.

### L — Liskov Substitution Principle (LSP)
- Every implementation of an interface (`MediaStorageService`, repositories, `ChatEventPublisher`, `SocketCommandHandler`) must honor the exact contract, exception types, and non-null/ordering guarantees of its supertype without surprising callers.
- Storage implementations (`LocalMediaStorageService`, `StratusMediaStorageService`, `GcsMediaStorageService`) must all return canonical relative `/uploads/...` paths and preserve extension/content-type semantics.

### I — Interface Segregation Principle (ISP)
- Avoid "god" repository or service interfaces. Split interfaces by aggregate and capability (e.g., `ConversationRepository`, `MessageRepository`, `MessageReactionRepository` instead of one large `ChatRepository`).
- UseCases and controllers must only depend on the narrow interfaces they actually call.

### D — Dependency Inversion Principle (DIP)
- High-level domain UseCases must depend on abstractions (`ConversationRepository`, `ChatEventPublisher`, `MediaStorageService`), never on concrete data sources, Exposed tables, or `ChatConnectionManager`.
- Transport/data adapters (`WebSocketChatEventPublisher`, `UserTableChatLookup`, `ChatConnectionManager : ChatSessionRegistry`) implement interfaces defined for higher layers and are wired exclusively in Koin DI modules (`coreModule`, `dataModule`, `domainModule`, `chatModule`, `appModule`).

---

## 3. Database, Error Handling & Verification Rules

- **Schema & Enum Safety**:
  - Exposed `enumeration("col", Enum::class)` columns store **ordinals**. Always append new enum values at the **end** of existing enums (e.g., `MessageType`) so existing database rows do not shift meaning.
  - Register new tables in `AllTables` (`DatabaseTable.kt`); put chat tables requiring column migration in `MigratableSchemaTables`.
- **Single Error Mapping**:
  - Throw shared exceptions from `com.ranjan.core.exception` (`ValidationException`, `UnauthorizedException`, `ForbiddenException`, `ResourceNotFoundException`, `PayloadTooLargeException`) and let `StatusPagesPlugin` (REST) or `SocketCommandDispatcher` (WS) translate them uniformly.
- **No Unverified Claims**:
  - Every new endpoint, media constraint, or WebSocket event must include automated tests (H2 in-memory DB + Ktor `testApplication`), and `./gradlew test --rerun-tasks` must pass after the final edit.
