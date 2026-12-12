# Архитектура Java-микросервиса интеграции Google Calendar

## Назначение и границы ответственности

`calendar-integration-service` — отдельный Spring Boot 4 / Java 21 сервис, который изолирует работу с Google OAuth 2.0 и Google Calendar API от основного FEELO backend. Сервис хранит OAuth credentials и соответствия между задачами FEELO и событиями Google Calendar. Основной backend остаётся точкой входа для пользовательских запросов и передаёт идентификатор пользователя из проверенного JWT.

## Компоненты

| Слой | Компоненты | Ответственность |
|---|---|---|
| API | `GoogleOAuthController`, `GoogleCalendarEventController`, `ApiExceptionHandler` | HTTP endpoints, валидация запросов, единый формат ошибок |
| Application | `GoogleOAuthService`, `GoogleCalendarEventService` | OAuth lifecycle, refresh, CRUD событий, привязка события к задаче |
| Google infrastructure | `GoogleOAuthClient`, `GoogleCalendarClient`, `GoogleApiRetry`, `GoogleTokenEncryptor` | HTTP-вызовы Google, ограниченные повторы, шифрование токенов |
| Persistence | JPA entities/repositories | Хранение OAuth state, credentials и связей task-event в PostgreSQL |
| Security | `InternalApiKeyFilter` | Защита внутренних endpoint общим секретом между core API и микросервисом; OAuth callback остаётся публичным для Google |

## Поток OAuth 2.0

1. Авторизованный FEELO backend передаёт `userId` в Java-сервис и получает URL авторизации.
2. Java-сервис создаёт криптографически случайный `state` (32 байта), сохраняет его в PostgreSQL с TTL и добавляет в authorization URL.
3. Браузер пользователя переходит на Google consent screen. Запрашивается scope `https://www.googleapis.com/auth/calendar.events` и offline access.
4. Google перенаправляет браузер на callback. Сервис проверяет и одноразово потребляет `state`, затем обменивает authorization code на токены.
5. Access/refresh tokens шифруются AES-256-GCM до записи в PostgreSQL.
6. При работе с Calendar сервис получает действующий access token. Если срок действия истекает, он обновляет его через refresh token; параллельные refresh-запросы для одной записи сериализуются блокировкой БД.
7. При disconnect сервис пытается отозвать токен в Google и в любом случае удаляет локальные credentials.

## Поток синхронизации задачи

- Ключ локальной связи — пара `user_id + task_id`; на неё наложено уникальное ограничение.
- При первом связывании сервис создаёт событие в `primary` calendar и сохраняет `google_event_id` и `html_link`.
- При повторном запросе сервис обновляет существующее событие, а не создаёт новое.
- Если Google сообщает `404` для ранее связанного события, сервис создаёт событие заново и обновляет локальную связь.
- При удалении сервис удаляет событие в Google и локальную связь. Если Google-событие уже отсутствует (`404`), локальная устаревшая связь всё равно удаляется.
- Если удалённое в Google событие было создано, но локальная запись связи не сохранилась, выполняется best-effort compensating delete, чтобы уменьшить риск orphan events.

## Ошибки и устойчивость

- Для идемпотентных `GET`, `PUT` и `DELETE` Google Calendar API предусмотрены ограниченные повторы для сетевых сбоев, HTTP `429` и `5xx`; учитывается числовой `Retry-After`, если он передан.
- `POST` создания события автоматически не повторяется: после сетевого тайм-аута неизвестно, создал ли Google событие, и слепой повтор может создать дубликат.
- HTTP-ошибки Google преобразуются в контролируемые API-ответы; `429` транслируется как временная недоступность.
- Сохранение локальной связи после внешнего создания защищено компенсирующим удалением. Это best-effort механизм, а не распределённая транзакция; для строгой гарантии доставки в дальнейшем потребуется transactional outbox/reconciliation job.

## Переменные окружения

См. `GOOGLE_CALENDAR_TASK_LINK.md`. Секреты не должны попадать в git, логи или Docker image. `GOOGLE_TOKEN_ENCRYPTION_KEY` — Base64 от 32 случайных байт. `CALENDAR_INTERNAL_API_KEY` — общий секрет длиной не менее 32 символов.

## Ограничения текущей реализации

- Внешний end-to-end OAuth/Calendar сценарий нельзя подтвердить без настроенного Google Cloud OAuth client, redirect URI, согласия пользователя и тестового Google аккаунта.
- Взаимодействие Google API и PostgreSQL не является атомарной распределённой транзакцией. Компенсирующее удаление снижает риск рассинхронизации, но не исключает его при одновременном отказе Google и БД.
- Сервис использует `primary` calendar. Поддержка выбора нескольких календарей и фоновой двусторонней синхронизации не входит в текущий scope.

## Автоматические проверки

Запуск локально (Java 21 и Maven 3.9+):

```bash
mvn -B verify
```

Unit tests проверяют валидацию интервалов/дат/часовых поясов, повторные попытки временно неуспешных запросов, шифрование токенов и сохранение/компенсацию связи FEELO task ↔ Google event. `@SpringBootTest` использует H2 из `src/test/resources/application.properties`; production PostgreSQL не требуется для обычного набора тестов. Docker build выполняет `mvn verify`, а не пропускает тесты.
