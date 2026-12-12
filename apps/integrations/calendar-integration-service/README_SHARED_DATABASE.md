# FEELO — Google Calendar Integration Service

Этот архив содержит только Java-микросервис `calendar-integration-service`.
Файлы Core (`backend/apps/core/Feelo`), его `docker-compose.yml`, C#-исходники и конфигурация Core в архив не включены и не изменяются.

## Подключение к PostgreSQL Core

Сервис рассчитан на подключение к той же PostgreSQL-базе, что и Core.
Перед запуском укажите те же значения `DB_NAME`, `POSTGRES_USER` и `POSTGRES_PASSWORD`, которые используются в конфигурации Core.

### Запуск из PowerShell локально

Если PostgreSQL Core запущен через Docker Compose Core и опубликован на порту `5433`, выполните в этом окне PowerShell:

```powershell
$env:DB_HOST = "localhost"
$env:DB_PORT = "5433"
$env:DB_NAME = "ИМЯ_БАЗЫ_CORE"
$env:POSTGRES_USER = "ПОЛЬЗОВАТЕЛЬ_POSTGRES"
$env:POSTGRES_PASSWORD = "ПАРОЛЬ_POSTGRES"

$env:GOOGLE_CLIENT_ID = "ВАШ_GOOGLE_CLIENT_ID"
$env:GOOGLE_CLIENT_SECRET = "ВАШ_GOOGLE_CLIENT_SECRET"
$env:GOOGLE_TOKEN_ENCRYPTION_KEY = "ВАШ_КЛЮЧ_ШИФРОВАНИЯ"

.\mvnw.cmd spring-boot:run
```

Swagger UI после запуска: `http://localhost:8081/swagger-ui/index.html`

Значения БД должны совпадать с Core. Не используйте имя `feelo_calendar`, если это отдельная база, а не база Core.

## Важно

- Этот микросервис не создаёт и не настраивает PostgreSQL-контейнер Core.
- Он не изменяет `docker-compose.yml` Core и не запускает Core.
- `spring.jpa.hibernate.ddl-auto=update` создаёт/обновляет таблицы самого Java-сервиса в указанной базе. Не меняйте это значение без проверки миграций и схемы.
- Для реального OAuth callback проверьте, что URI в Google Cloud Console совпадает с `google.oauth.redirect-uri` в `src/main/resources/application.properties`.
- Не публикуйте пароли, Google client secret или ключ шифрования.
