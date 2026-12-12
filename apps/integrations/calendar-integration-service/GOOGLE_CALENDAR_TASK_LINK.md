# Google Calendar ↔ FEELO task link

The calendar integration service stores the external Google event ID against the pair `userId + taskId` in `task_calendar_events`. This makes repeated create requests idempotent: an existing linked event is updated instead of creating a duplicate.

## Endpoints

All endpoints below are served by `calendar-integration-service`.

- `POST /api/google/calendar/tasks/{taskId}/event?userId={userId}` — create an event and link it to the FEELO task; if a link already exists, update that event.
- `GET /api/google/calendar/tasks/{taskId}/event?userId={userId}` — retrieve the stored link.
- `DELETE /api/google/calendar/tasks/{taskId}/event?userId={userId}` — delete the Google event and then remove the link. If the event was already deleted in Google, the stale link is still removed.
- Existing `POST /api/google/calendar/events`, `PUT /api/google/calendar/events/{eventId}`, and `DELETE /api/google/calendar/events/{eventId}` remain available for direct event operations.

Example request body:

```json
{
  "summary": "Prepare project presentation",
  "description": "FEELO task",
  "location": "",
  "start": { "dateTime": "2026-11-22T10:00:00-05:00", "timeZone": "America/New_York" },
  "end": { "dateTime": "2026-11-22T11:00:00-05:00", "timeZone": "America/New_York" }
}
```

The response contains `taskId`, `googleEventId`, `calendarId`, `htmlLink`, `syncStatus`, and `updatedAt`.

## Configuration

Set the following environment variables before starting the service:

- `GOOGLE_CLIENT_ID`
- `GOOGLE_CLIENT_SECRET`
- `GOOGLE_TOKEN_ENCRYPTION_KEY` (Base64-encoded 32-byte key for AES-256-GCM)
- `CALENDAR_INTERNAL_API_KEY` (shared secret, at least 32 characters; must match the core API configuration)
- `GOOGLE_REDIRECT_URI` (must exactly match the redirect URI configured in Google Cloud Console)
- `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD`
- `GOOGLE_API_RETRY_MAX_ATTEMPTS` (optional; default `3`, maximum `5`)

The compose file now includes the calendar service and points it at the existing PostgreSQL container. The OAuth redirect URI for local compose defaults to `http://localhost:8081/api/oauth/google/callback`. The internal API key is sent by the .NET core API and required by private calendar/OAuth endpoints; the Google callback is the only public OAuth endpoint. Set the same `CALENDAR_INTERNAL_API_KEY` for both services.

## OAuth connection flow

Google OAuth is handled by `calendar-integration-service`; the user-facing entry point is the authenticated .NET core API:

- `GET /calendar/google/connect` — starts OAuth for the user identified by the JWT and redirects the browser to Google.
- `GET /calendar/google/status` — returns `{ "connected": true|false }` for the authenticated user.
- `DELETE /calendar/google/disconnect` — revokes the Google token where possible and removes the locally stored credentials.

The service exposes internal OAuth operations `GET /api/oauth/google/authorization-url?userId=...`, `/status`, and `/disconnect`. Google returns to `/api/oauth/google/callback`. The callback completes the token exchange and displays a small server-generated result page; no frontend application or frontend redirect URL is required. Check the connection using the authenticated core API endpoint.

OAuth `state` values are cryptographically random, stored in PostgreSQL, single-use, and expire after `GOOGLE_OAUTH_STATE_TTL_SECONDS` (600 seconds by default). Access and refresh tokens are encrypted with AES-256-GCM before persistence. Refresh tokens are retained when Google omits a replacement token, and invalidated credentials are removed when Google returns `invalid_grant`.

### Google Cloud setup

1. Create an OAuth 2.0 Client ID of type Web application in Google Cloud Console.
2. Add the exact value of `GOOGLE_REDIRECT_URI` to Authorized redirect URIs.
3. Enable the Google Calendar API and configure the OAuth consent screen.
4. Use the `https://www.googleapis.com/auth/calendar.events` scope (or a narrower scope if the required operations change).
5. Set `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_REDIRECT_URI`, and `GOOGLE_TOKEN_ENCRYPTION_KEY` in the environment.

Generate a valid 32-byte encryption key encoded as Base64, for example with `openssl rand -base64 32`. Do not commit real credentials or encryption keys.

## .NET core API integration

The authenticated core API exposes task-level operations:

- `POST /tasks/{taskId}/calendar` — explicitly link the owned FEELO task to Google Calendar (creates or updates its event).
- `DELETE /tasks/{taskId}/calendar` — remove the event link without deleting the FEELO task.
- `PUT /tasks/{taskId}/` — after persisting a task change, updates the Google event only when a link exists.
- `DELETE /tasks/{taskId}/` — removes the linked Google event first; if Calendar deletion fails, the FEELO task is retained and the API returns an error.

The core API derives `userId` from the authenticated JWT claim (`ClaimTypes.PrimarySid`) for task and OAuth operations; clients do not submit the user ID. Configure `Calendar__BaseUrl` for the service URL (Docker Compose uses `http://calendar-integration:8080`). Task timestamps are sent as UTC instants with `timeZone: UTC`; unspecified .NET `DateTime` values are interpreted as UTC.

A missing task-event link returns `404` for lookup and `204` for delete (idempotent unlink). This lets the .NET service distinguish an unlinked task from an integration failure during task updates.


## Backend-only usage (no frontend)

1. Obtain a valid FEELO JWT for the user.
2. Call `GET /calendar/google/connect` on the core API with that JWT. The API redirects the browser to Google.
3. Sign in and grant Calendar access. Google redirects to the calendar service callback, which displays a success or error page generated by the backend.
4. Call `GET /calendar/google/status` on the core API with the same JWT to confirm the connection.
5. Use `POST /tasks/{taskId}/calendar` to link a task to a Google Calendar event.

The internal calendar-service OAuth endpoints are intended for service-to-service calls; use the authenticated core API routes for user operations.

## Reliability and tests

- Event request validation requires exactly one of `dateTime` or `date` for each endpoint, validates ISO date/time values and IANA time zones, requires matching start/end representations, and checks that end is after start.
- Idempotent Google API operations (`GET`, `PUT`, `DELETE`) use bounded retries for network errors, HTTP 429 and 5xx. Event creation (`POST`) is not automatically retried to avoid duplicate events after ambiguous network timeouts.
- If Google creates a task event but local persistence fails, the service attempts a compensating delete. This is best-effort; a transactional outbox/reconciliation job would be needed for stronger distributed consistency.
- OAuth state is consumed under a database lock. Refresh operations for a user's credentials are serialized to prevent concurrent refresh races.
- Run automated tests with Java 21 and Maven: `mvn -B verify`. Tests use an in-memory H2 database and do not require Google credentials. A real end-to-end test still requires a configured Google Cloud OAuth client and a test Google account.


## Troubleshooting: Hibernate cannot determine the PostgreSQL dialect

If startup fails with `Unable to determine Dialect without JDBC metadata`, first verify that PostgreSQL is running and that the calendar service can reach it. The service uses `DB_HOST` (default `localhost`), `DB_PORT` (default `5432`), `DB_NAME` (default `feelo`), `DB_USER` (default `postgres`) and `DB_PASSWORD`. An explicit PostgreSQL dialect is configured, but this does not replace a working database connection.

### Run the complete stack with Docker Compose

Run these commands from `backend/apps/core/Feelo`, after creating `.env` from `.env.example` and filling in the secrets:

```bash
docker compose up -d --build postgres
docker compose up -d --build calendar-integration
docker compose logs -f calendar-integration
```

To run the whole application, use `docker compose up -d --build`. The Compose configuration waits for PostgreSQL's health check before starting the calendar integration service.

### Run the Java service directly from an IDE

Start PostgreSQL first, create the configured database, and set the database variables in the IDE run configuration. For a local PostgreSQL instance the defaults expect `localhost:5432`, database `feelo`, user `postgres`; set `DB_PASSWORD` to the actual password. Do not use the Compose hostname `postgres` when running the Java process directly on the host; that hostname is only resolvable from the Compose network.

If it still fails, inspect the first `Connection refused`, `password authentication failed`, `database does not exist`, or DNS error earlier in the log. The Hibernate dialect message can be a downstream symptom of the failed JDBC connection.
