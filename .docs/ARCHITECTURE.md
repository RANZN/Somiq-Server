# SomiQ — backend architecture

This document describes how the Ktor server is structured, why it is shaped that way, and the conventions to follow when adding features.

## Goals

- **Clear layers**: HTTP concerns stay in `server`, business rules in `domain`, persistence and external adapters in `data`, and shared infrastructure in `:core`.
- **No framework types in domain**: The `domain` layer does not import Ktor or Exposed types (e.g., avoid `io.ktor.server.plugins.NotFoundException` in use cases).
- **One place for HTTP error mapping**: Shared exceptions in `com.ranjan.core.exception` are turned into JSON (`ErrorResponse(message)`) + HTTP status codes in `Application.configureExceptionHandling()` (`core/plugin/StatusPagesPlugin.kt`).

## Modules and package layout

The Gradle build (`settings.gradle.kts`) has three modules:

| Module | Package | Responsibility |
|---|---|---|
| `:core` | `com.ranjan.core` | Shared infrastructure: typed YAML config (`config`), HikariCP/Exposed `DatabaseFactory` & `dbQuery` (`db`), Koin modules (`di`), exceptions (`exception`), shared DTOs (`model`), Ktor plugins (`plugin`), storage backends (`storage`), and utilities (`util`) |
| `:chat` | `com.ranjan.chat` | Chat feature module (in progress; depends on `:core`) with internal `api`, `domain`, `data`, `di` (`chatModule`), and `websocket` packages |
| Root (`:`) | `com.ranjan.server` | Ktor `Application` wiring (`Routes.kt`), feature `*Routes.kt`, `*Controller.kt`, `ApplicationCall` helpers, `appModule` |
| Root (`:`) | `com.ranjan.domain` | Use cases, repository **interfaces**, domain models, `MediaUploadPaths`, `domainModule` |
| Root (`:`) | `com.ranjan.data` | Repository **implementations**, Exposed tables, `SchemaInitializer`, JWT token service adapters (`JwtAuthTokenService`, `JwtRefreshTokenService`, `JwtSignupTokenService`), `dataModule` |

Dependency direction: **`server` → `domain` ← `data`**, with all three depending on **`:core`** (domain depends on `:core` for exceptions, `MediaStorageService`, and `TimeProvider`, without importing Ktor or Exposed).

## Configuration and startup

`Application.module()` (`src/main/kotlin/com/ranjan/Application.kt`) decodes `AppConfig.from(environment.config)` from `src/main/resources/application.yaml` into typed `@Serializable` config classes (`AppEnv`, `CorsConfig`, `DatabaseConfig`, `JwtConfig`, `StorageConfig`), then installs:

1. `configureKoin(config)`
2. `configureDatabase()` — runs `SchemaInitializer.init(database)`, which calls `SchemaUtils.create` for missing tables only (existing tables are never altered automatically)
3. `configureSerialization()` (`core/plugin/SerializationPlugin.kt`)
4. `configureSecurity(config.jwt)` (`core/plugin/SecurityPlugin.kt`)
5. `configureRoutes()` (`server/Routes.kt`)
6. `configureExceptionHandling()` (`core/plugin/StatusPagesPlugin.kt`)
7. `configureCORS(config.env, config.cors)` (`core/plugin/CorsPlugin.kt`) — allows configured `allowedHosts` in `PRODUCTION` and `anyHost()` in `LOCAL`

## Dependency injection (Koin)

- **`configModule(config)`** — binds `AppConfig`.
- **`coreModule`** — includes `databaseModule` (`DatabaseConfig`, `Database`) and `storageModule` (`StorageConfig`, `HttpClient`, `MediaStorageService`), plus `CorsConfig`, `JwtConfig`, and `TimeProvider`.
- **`dataModule`** — repository implementations and JWT token service providers (`AuthTokenProvider`, `RefreshTokenService`, `SignupTokenService`).
- **`domainModule`** — use cases (typically `factoryOf`).
- **`appModule`** — controllers (typically `singleOf`).

Load order in `Application.configureKoin(config)`: `configModule(config)`, `coreModule`, `dataModule`, `domainModule`, `appModule`. (`chatModule` in `:chat` is defined separately for when chat handlers are wired in.)

## Request flow

1. **Routes** (`*Routes.kt`, registered in `Routes.kt`) — register paths, `authenticate(...)` blocks where needed, and delegate to a controller method.
2. **Controllers** (`*Controller.kt`) — parse `ApplicationCall` (query, body, path, multipart), call use cases, and map `Result` to HTTP responses.
3. **Use cases** — orchestrate one user action; depend on repository interfaces (and `:core` abstractions such as `MediaStorageService` or `TimeProvider`); throw or return `Result` with **core exceptions** inside.
4. **Repositories** — implement persistence via Exposed + `db.dbQuery`; may throw `ResourceNotFoundException` / `ForbiddenException` / `ValidationException` when appropriate.

## Authentication

- **JWT** is configured in `Application.configureSecurity(config.jwt)` (`core/plugin/SecurityPlugin.kt`) using two named providers from `JwtConfig`:
  - `JwtConfig.NAME` (`"auth-jwt"`) — validates access tokens carrying the `userId` claim.
  - `JwtConfig.SIGNUP_NAME` (`"signup-jwt"`) — validates short-lived signup tokens carrying `signupAudience`, `purpose = "signup"`, and the `phone` claim.
- **Protected routes** use `authenticate(JwtConfig.NAME) { ... }` in route files. `POST /v1/media/upload` uses `authenticate(JwtConfig.NAME, JwtConfig.SIGNUP_NAME, optional = true)` so both authenticated users and signup flows (`type=profile_pic`) can upload.
- **Controllers** read the current user with `ApplicationCall.userId()` / `userIdOrNull()` / `getUserIdAndViewerId()` (see `server/common/extension/ApplicationCallExtension.kt`).
- **Convention**: Prefer declaring auth on the **route** for endpoints that always require a token. For mixed public vs authenticated flows (e.g. paginated feeds), the controller may use `userIdOrNull()` or throw `UnauthorizedException` when a page requires auth.

### Device-bound token policy

- OTP verify request carries `deviceId` from client.
- Access, refresh, and signup JWTs include `deviceId` claim.
- `refresh_tokens` table stores `device_id` for each refresh token.
- Refresh flow validates **userId + token + deviceId** against DB before issuing new access token.
- If DB row is missing or device mismatch occurs, refresh fails with **401 Unauthorized**.

## Media upload and serving

Media storage is standardized around canonical **relative public paths** (`/uploads/...`) rather than embedding request host/scheme or backend URLs into stored values:

- **`MediaPaths`** (`core/storage/MediaPaths.kt`) — defines `UPLOADS_DIR` (`"uploads"`), `ROUTE_PREFIX` (`"/uploads"`), `objectKey(subDir, fileName)`, and `publicPath(subDir, fileName)`.
- **`MediaUploadPaths`** (`domain/media/MediaUploadPaths.kt`) — defines feature upload subdirectories:
  - Authenticated profile picture: `{userId}/profile_pic`
  - Signup profile picture: `signup/{digitsOnlyPhone}/profile_pic`
  - Post media: `{userId}/posts/{timestampMillis}`
- **`UploadMediaUseCase`** (`domain/media/usecase/UploadMediaUseCase.kt`) — resolves the upload subdirectory (verifying the user or signup token), delegates storage to `MediaStorageService` (`saveStream` / `saveBytes`), returns the canonical relative path, and exposes `fetchMedia(objectKey)` for serving.
- **`MediaStorageService`** (`core/storage/MediaStorageService.kt`) — implemented per `StorageConfig` (`STRATUS`, `GCS`, or `LOCAL` in `storageModule`):
  - **`StratusMediaStorageService`**: detects file format via `FileFormatDetector`, uploads to Zoho Catalyst Stratus via `StratusClient`, and fetches via presigned download URLs (`MediaFetchResult.Redirect`, `maxAgeSeconds = 2700`), falling back to direct bytes on presign failure.
  - **`GcsMediaStorageService`**: uploads to Google Cloud Storage and returns `MediaFetchResult.Bytes`.
  - **`LocalMediaStorageService`**: writes under `./uploads` (10 MB limit) and is served directly by Ktor `staticFiles` on `/uploads`.
- **Serving (`GET /uploads/{path...}`)** (`MediaRoutes.kt` / `MediaController.serveMedia`): for `STRATUS` and `GCS`, validates path segments (rejecting `.`, `..`, `\`, or blank segments) and responds with either a `302` redirect to the presigned URL or `200`/`304` cached bytes (`ETag` + `Cache-Control: public, max-age=31536000, immutable`).

## Core exceptions (single source of truth)

All defined in `com.ranjan.core.exception` (`core/src/main/kotlin/com/ranjan/core/exception/Exceptions.kt`):

| Exception | Typical HTTP mapping |
|---|---|
| `InvalidUserIdException` | 400 |
| `ValidationException` | 400 |
| `UnauthorizedException` | 401 |
| `ForbiddenException` | 403 |
| `ResourceNotFoundException` | 404 |

`Application.configureExceptionHandling()` registers these so responses use `ErrorResponse(message)` JSON where applicable.

### Controllers and `Result`

Many use cases return `Result<T>` and capture failures with `runCatching`. When the failure is an exception above, controllers **rethrow** it so `StatusPages` produces a consistent JSON body:

```kotlin
result.onFailure { ex ->
    when (ex) {
        is ResourceNotFoundException, is ForbiddenException -> throw ex
        else -> call.respond(HttpStatusCode.InternalServerError, ErrorResponse("..."))
    }
}
```

Avoid duplicating `HttpStatusCode.NotFound` / `Forbidden` in every controller for the same exception types.

## Adding a new feature

1. Define or extend **domain models** and a **repository interface** in `domain`.
2. Implement the repository in **data** (Exposed + `db.dbQuery`) and register any new table in `AllTables` so `SchemaInitializer` creates it.
3. Add **use cases** and register them in `domainModule`.
4. Add **controller** methods + **routes**; register the controller in `appModule` and mount the routes in `Routes.kt`.
5. If you need a new HTTP error class, add an exception in `com.ranjan.core.exception` and map it in `configureExceptionHandling()`.

## Optional future improvements

- Complete `:chat` module implementation and wire `chatModule` into `Application.configureKoin()`.
- Optionally split root `src/` into `:domain`, `:data`, and `:server` Gradle modules to enforce layer boundaries at compile time.
- Align `ApplicationCall.userId()` failures with `UnauthorizedException` instead of `IllegalStateException` for a single auth error path.

## Changelog (architecture)

- **Extracted `:core` and `:chat` Gradle modules**: moved config, database, Koin infrastructure modules, exceptions, Ktor plugins, storage backends, and utilities into `:core`, and scaffolded `:chat`.
- **Migrated configuration to typed `application.yaml` sections**: `AppConfig` decodes `app`, `cors`, `jwt`, `database`, and `storage` settings into validated `@Serializable` models; `CorsPlugin` enforces `allowedHosts` in `PRODUCTION`.
- **Standardized media paths and serving**: storage backends return canonical relative `/uploads/...` paths (`MediaPaths`, `MediaUploadPaths`, `UploadMediaUseCase`), removed per-controller URL rewriting (`MediaUrlMapper` / `PostUrlMapper`), and added `GET /uploads/{path...}` with Stratus presigned redirects and ETag caching.
- **Domain exceptions consolidated** into `com.ranjan.core.exception` (replacing `com.ranjan.domain.exception` and `domain/common/exceptions`), with centralized HTTP mapping in `StatusPagesPlugin`.
- **Ktor `NotFoundException` removed** from domain and data layers; replaced with `ResourceNotFoundException`.
- **Fixed** post update/delete controller branches that referenced `AccessDeniedException` (use cases emit `ForbiddenException`).
- **Added device-bound refresh security**: persisted `device_id` in `refresh_tokens` and enforced match during token refresh.
