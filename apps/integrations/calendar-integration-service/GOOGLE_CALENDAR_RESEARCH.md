# Исследование Google Calendar API и OAuth 2.0 для FEELO

## Цель

Выбрать способ безопасного подключения пользовательского календаря Google к задачам FEELO, обеспечить создание, изменение и удаление событий без передачи OAuth-токенов клиентскому приложению.

## Выбранный API

Используется Google Calendar API v3 с базовым адресом `https://www.googleapis.com/calendar/v3` и календарём `primary` текущего авторизованного пользователя.

| Операция FEELO | Метод Google Calendar API | HTTP |
|---|---|---|
| Получить события за период | `events.list` | `GET /calendars/primary/events` |
| Создать событие | `events.insert` | `POST /calendars/primary/events` |
| Обновить событие | `events.update` | `PUT /calendars/primary/events/{eventId}` |
| Удалить событие | `events.delete` | `DELETE /calendars/primary/events/{eventId}` |

Обновление через `events.update` заменяет ресурс события целиком, а не выполняет частичное обновление. Поэтому сервис отправляет полный объект события с `summary`, `start` и `end`. Для частичного обновления Google предлагает `patch`, но оно не требуется текущему контракту FEELO.

## OAuth 2.0

Выбран OAuth 2.0 Authorization Code flow для web server application. Java-сервис выполняет обмен кода на токены на серверной стороне. Запрашивается минимально необходимый scope для чтения/изменения событий: `https://www.googleapis.com/auth/calendar.events`.

Используются параметры:

- `response_type=code` — authorization code flow;
- `access_type=offline` — получение refresh token для фоновых запросов;
- `state` — случайный одноразовый маркер для защиты callback от CSRF;
- `include_granted_scopes=true` — incremental authorization;
- `prompt=consent` — явный запрос consent в текущей реализации, чтобы пользователь мог повторно выдать доступ и получить refresh token при переподключении.

Refresh token хранится в зашифрованном виде. Google может не возвращать refresh token при повторной авторизации; в этом случае существующий refresh token сохраняется. При `invalid_grant` локальные credentials удаляются, и пользователю требуется переподключить календарь.

## Безопасность хранения

Access и refresh tokens шифруются AES/GCM/NoPadding с 256-битным ключом, уникальным 12-байтовым IV и 128-битным authentication tag. Ключ поступает из переменной окружения и не хранится в исходном коде. OAuth state хранится в PostgreSQL, имеет ограниченный TTL и используется один раз.

Внутренние API Java-сервиса защищены `X-FEELO-INTERNAL-KEY`; публичным исключением является OAuth callback, на который Google должен иметь возможность перенаправить пользователя. Пользовательский `userId` должен приходить только из доверенного FEELO backend, который извлекает его из проверенного JWT.

## Обработка временных отказов

Повторяются только идемпотентные запросы чтения, обновления и удаления при сетевых сбоях, `429` и `5xx`. Создание события через `POST` не повторяется автоматически, так как после сетевого тайм-аута неизвестно, выполнил ли Google операцию. Такой подход предотвращает типичный сценарий создания дубликатов из-за слепого повтора.

## Почему отдельный Java-микросервис

- OAuth client secret и токены остаются на серверной стороне.
- Интеграционный код отделён от доменной логики задач FEELO.
- Связи FEELO task ↔ Google event хранятся отдельно и имеют уникальные ограничения.
- Провайдерный слой можно расширить для других календарных систем без переноса OAuth-логики в основной backend.

## Официальные источники

- Google OAuth 2.0 for Web Server Applications: https://developers.google.com/identity/protocols/oauth2/web-server
- Google OAuth 2.0 Best Practices: https://developers.google.com/identity/protocols/oauth2/resources/best-practices
- Google Calendar API v3 Events reference: https://developers.google.com/workspace/calendar/api/v3/reference/events
- Google Calendar API `events.update`: https://developers.google.com/workspace/calendar/api/v3/reference/events/update
- Google Calendar API reference: https://developers.google.com/workspace/calendar/api/v3/reference
