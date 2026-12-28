# План: Клонирование конфигурации (Clone / Duplicate Configuration)

> **Статус:** реализовано (2026-12-27). Backend + Frontend + тесты зелёные. Осталась выкатка
> на прод `qmdm.qrity.kz`.
> **Задача:** создать независимую конфигурацию на основе существующей — с переносом всех
> настроек, политик, приложений и пакетов приложений, но **без переноса привязанных устройств**.

---

## 1. Решение

**Клонирование выполняет сервер** (`POST /api/configurations/{id}/duplicate`) — **deep-copy**
в одной транзакции. Альтернатива «собрать `ConfigurationRequest` на панели и вызвать обычный
create» **отклонена**: панель формирует тело вручную и легко теряет поля (`password`,
`certificateIds`, `apnSettings`), а серверный копир гарантирует перенос всех полей.

**Привязанные устройства НЕ переносятся:** создаётся новая запись `Configuration`;
`devices.configuration_id` остаётся у источника. Push `configUpdated` **не публикуется** —
будить парк нечем (у копии нет устройств).

## 2. Что переносится

| Категория | Поля / коллекции |
|---|---|
| «Плоские» настройки и политики | все поля `Configuration` (дизайн, киоск, ограничения, безопасность G9, compliance B1.1, APN-флаг, roam, org name и т. д.) |
| Приложения | `configuration_applications` (версия, ярлык, скрытие, per-config `runAfterInstall`/`runAtBoot`, `iconText`/`iconUrl`) |
| Настройки приложений | `applicationSettings` |
| Файлы | `files` |
| Действия | `actions` |
| Правила логирования | `loggingRules` |
| Точки доступа APN | `configuration_apns` (пароль APN хранится в конфигурации — переносится) |
| CA-сертификаты | привязки `configuration_certificates` (по id, сертификаты не дублируются) |

**Что НЕ переносится:** `id` (новый UUID), `createdAt`/`updatedAt` (пересоздаются),
**привязанные устройства**.

**Секреты:** хеш киоск-пароля, пароль Wi-Fi и пароль APN переносятся как часть конфигурации,
но в лог/аудит **не** попадают (`04-security-mdm.md` §1.2).

## 3. Изменения в коде

### Backend
- `dto/DuplicateConfigurationRequest.java` — `name` (`@Size(max=255)`), опционально.
- `service/ConfigurationService` — `duplicateConfiguration(sourceId, request)` + приватные
  `copyScalarFields`, `copyComplianceAndSecurity`, `copyChildCollections` и по методу на коллекцию
  (`copyApplications`, `copyApplicationSettings`, `copyFiles`, `copyLoggingRules`, `copyActions`,
  `copyApns`, `copyCertificates`), `resolveCopyName`.
- `controller/ConfigurationController` — `POST /{id}/duplicate` (`@PreAuthorize("hasAuthority('device:write')")`),
  аудит `CREATE`/`CONFIGURATION` (`details = {name, sourceId}`).

### Frontend
- `api/configurations.ts` — `useDuplicateConfiguration()`.
- `types/index.ts` — `DuplicateConfigurationRequest`.
- `pages/Configurations.tsx` — кнопка «Клонировать» (иконка `Copy`) в ряду действий.
- `components/configuration/DuplicateConfigurationDialog.tsx` — модальное окно (нативный `<dialog>`,
  `useModalDialog`, `key` по id источника, предзаполнение «<имя> (копия)»).

## 4. Контракт (`.clinerules/03-api-contracts.md` §4.3, C6)

```
POST /api/configurations/{id}/duplicate
Body: DuplicateConfigurationRequest { name?: string }
Resp: ConfigurationResponse
Auth: device:write
Коды: 200; 404 — источник не найден
```

## 5. Валидация

- Backend: `.\gradlew.bat compileJava` + `.\gradlew.bat test` → **BUILD SUCCESSFUL**;
  `ConfigurationServiceDuplicateTest` — **5/5**.
- Frontend: `npm run typecheck:all`, `npm run lint`, `npm run build` → без ошибок.
- Contract Guard: `.\gradlew.bat updateApiSnapshot` → дифф **+1** маршрут.

## 6. Границы

- **Миграций Flyway нет** (схема не меняется).
- **Контур `/rest/**` и Android-клиент не меняются** — клонирование чисто панельная операция.
- Права: `POST /api/configurations/**` → ADMIN/OPERATOR (существующее правило `SecurityConfig`).

## 7. Осталось

- Выкатка на прод `qmdm.qrity.kz` (backend + frontend).
- Приёмочный UI-прогон панели и проверка назначения клона на устройство (за владельцем).
