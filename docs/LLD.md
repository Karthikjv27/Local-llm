# Locie — Low-Level Design for the New Features

This document is the plan for the features added after the Swiss redesign:
settings, theme, file upload, web search, voice, login, export, and tool approvals.
It follows the project boundaries enforced by `ArchitectureTest`.

## Principles

- One feature, one backend package (`auth`, `settings`, `search`, plus additions to `rag`, `chat`).
- Slices depend in one direction only: `settings -> auth`, `chat -> rag`, `chat -> search`, `model` depends on nothing.
- Controllers are thin. Services hold logic. Repositories are only touched from services.
- External systems sit behind ports: `LlmProvider` (models), `WebSearchProvider` (search), `Embedder` (vectors).
- Every failure is a typed exception mapped to RFC 9457 problem details by `ApiExceptionHandler`.
- Frontend: one API client module, typed views mirroring backend records, one component per concern.
- Every feature has a small unit test for the logic that can break without a database.

## 1. Login (`auth` package)

Single local account protects the instance. Data stays shared, like AnythingLLM single-user mode.

**Data** (`V7__auth_and_settings.sql`):
- `users(id uuid pk, username text unique, password_hash text, created_at timestamptz)`.

**Flow**:
1. `GET /api/auth/me` -> `{authenticated, setupRequired, username}`.
   `setupRequired` is true while `users` is empty. This call also writes the CSRF cookie.
2. `POST /api/auth/setup {username, password}` -> only allowed while no user exists. Creates the user with a BCrypt hash, then signs in.
3. `POST /api/auth/login {username, password}` -> `AuthenticationManager` checks the hash, then a new session is created and the security context is saved (fixation safe).
4. `POST /api/auth/logout` -> clears the context and invalidates the session.
5. All `/api/**` except `/api/auth/**` and `/api/health` require an authenticated session. Missing session -> 401 problem detail.
6. `PUT /api/account/password {currentPassword, newPassword}` -> signed-in only; checks the current password, the 8–128 rule, and that the new one differs, then stores a new BCrypt hash. Lives in `AccountController` so it is not inside the open `/api/auth/**` paths.
7. Forgot password: `java -jar locie.jar --reset-password` (`PasswordResetCli`, no Spring, no session). Reads the DB settings from `application-local.properties` / `DB_*` env, reads the new password from the terminal twice (or `LOCIE_NEW_PASSWORD`), validates it with the same rule, and updates the single account's hash. Wrappers: `reset-password.cmd` / `reset-password.sh`. Whoever can run commands on this machine already owns the local data, so the machine itself is the proof; the login screen tells the user the command.

**Security**:
- Session cookie (`JSESSIONID`), `HttpOnly`, `SameSite=Lax`; no token in localStorage.
- CSRF: `CookieCsrfTokenRepository.withHttpOnlyFalse()` + `CsrfCookieFilter`. The SPA reads `XSRF-TOKEN` and sends `X-XSRF-TOKEN` on every non-GET request.
- Password rule: 8–128 chars. Username: 3–32 chars (`[A-Za-z0-9._-]`).

**Frontend**: `AuthScreen` shows Setup or Login based on `/api/auth/me`. `App` blocks the workspace until signed in. Logout lives in Settings.

## 2. Settings and theme (`settings` package)

**Data** (`V7`): `user_settings(user_id uuid pk -> users, theme, default_model, system_prompt, documents_enabled bool, web_search_enabled bool, tools_enabled bool, updated_at)`.
A row is created lazily on first read, so account creation does not depend on the settings package.

**API** (`SettingsController`, requires session):
- `GET /api/settings` -> `SettingsView`.
- `PUT /api/settings` -> partial update: only non-null fields change. `theme` is `SYSTEM | LIGHT | DARK` (default `SYSTEM`). `default_model` and `system_prompt` apply to new chats.

**Theme** (`frontend/src/lib/theme.ts`):
- `localStorage["locie.theme"]` is applied before first paint by a small inline script in `index.html`.
- `SYSTEM` follows `prefers-color-scheme` via a `matchMedia` listener.
- CSS: tokens defined twice (`:root` and `.dark`) in `index.css`; Tailwind reads them with `@theme inline`. Components keep using token names (`bg-paper`, `text-ink`, ...), so no component changes for theme.

## 3. Export (`chat` package)

- `GET /api/chats/{id}/export?format=markdown|json`.
- Markdown: human-readable, as before.
- JSON: lossless archive `{title, model, systemPrompt, createdAt, updatedAt, messages:[{role, content, model, error, cancelled, sources, timestamps, stats}]}`.
- `ChatExportService` owns both formats; the controller only maps them to a download response.
- Frontend: `Export MD` and `Export JSON` buttons in the chat header. Download uses `fetch` + blob so the session cookie and CSRF rules apply.

## 4. File upload / documents (`rag` package)

**Data** (`V8__uploads_and_search.sql`):
- `rag_documents.source` = `FOLDER | UPLOAD`. Uploaded files are stored in `locie.uploads-dir` under a UUID filename, with the original filename in `title`.
- Text chunks and embeddings reuse `rag_chunks`.

**Pipeline**: `upload -> validate size/type -> extract text -> chunk -> embed -> store document + chunks -> ready`.
- `DocumentTextExtractor`: text/code formats, PDF via PDFBox, DOCX via zip XML (`word/document.xml`).
- `UploadService`: writes the file, calls `RagService.indexUpload(...)`, and deletes the stored file when the document is removed.
- `RagService`: shared `writeDocument` helper for folder indexing and uploads (hash skip, chunking, embedding).
- API: `POST /api/rag/upload` (multipart `file`), `GET /api/rag/documents`, `DELETE /api/rag/documents/{id}`.

**Chat integration**: `SendMessageRequest` gains `useDocuments` (default true). `ChatService` only inserts retrieved passages when true. Sources are already stored on the reply (`MessageSource`) and are shown under the answer; paths starting with `http` render as web links.

**Frontend**: `Attach` button in the composer uploads a file and shows the result. Settings has a Documents section: upload, list, delete, and index a local folder.

## 5. Web search (`search` package)

**Port**: `WebSearchProvider { id(); available(); search(query, limit) -> List<SearchResult> }`.
**Adapters**:
- `DuckDuckGoSearchProvider`: keyless HTML endpoint, parses result links/snippets.
- `BraveSearchProvider`: enabled when `BRAVE_SEARCH_API_KEY` is set; JSON API.

`WebSearchService` picks the provider: configured id (`locie.search.provider=auto|duckduckgo|brave`), auto prefers Brave when keyed, else DuckDuckGo. Search and page fetching are separate steps; this build adds titles, URLs and snippets only.

**Chat integration**: `webSearch` flag on send/regenerate. When true, results are inserted as a system block after the chat's system prompt. Results are recorded as reply sources (URL, ordinal 0, score 0). A failed search degrades to a normal answer and logs a warning.
`GET /api/search/status` -> `{provider, available}` for the Settings screen.

## 6. Voice (frontend only)

- **Input**: `useSpeechRecognition` wraps browser `SpeechRecognition` / `webkitSpeechRecognition` (`lang = navigator.language`, interim results). The microphone button in the composer toggles dictation and appends the transcript. Hidden when the browser cannot recognize speech.
- **Output**: read-aloud button on each assistant reply uses `speechSynthesis`. Hidden when unsupported. A second click stops.
- No audio leaves the machine; no server component.

## 7. Tool approvals (`chat` + `command` packages)

- Tools are offered only when `locie.chat.tools-enabled=true`, **the user turns Tools on for that turn** (the settings default and the composer switch start off), **and** the model's Ollama capabilities include `tools`. Capability results are cached per model. This stops models like `llama3` from failing with a 400, and keeps small local models from writing raw tool JSON into normal replies.
- Lifecycle: model proposes -> `tool` SSE event -> reply saved -> `tool_calls` row `PENDING` -> card shown under the reply.
- Card actions: `POST /api/chats/{id}/tool-calls/{callId}/approve` (re-checks allowlist, runs once) or `.../deny`, then the UI streams `POST /api/chats/{id}/tool-calls/{callId}/continue`.
- `ToolCallView` gains `messageId` so the frontend groups each card under the reply that proposed it.
- Guards already in place: one decision per call, one continuation per call, stale turns rejected.

## Failure behaviour

| Case | Result |
| --- | --- |
| No session on `/api/**` | 401 problem detail |
| Wrong login | 400 `Wrong username or password` |
| Setup after first user | 400 `Setup has already been completed` |
| Upload wrong type / too large | 400 with the reason |
| Embedding model missing | Upload fails with 404 details; chat still works without retrieval |
| Web search provider fails | Reply answers without search; warning in log |
| Model does not support tools | Tools are not offered for that model |
