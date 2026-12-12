# Tech Spec — Статус TOTP устройства в карточке панели (`plan-totp-stepup.md` §7.3 п.2)

**Версия:** 1.0 · **Дата:** 2026-12-11 · **Статус:** ✅ **ВЫПОЛНЕНО И ПРОВЕРЕНО НА СТЕНДЕ (2026-12-12).**
Реализовано и выкачено: миграция `V49` (**применена на проде: Flyway 48 → 49**, колонка `security_totp_enabled` подтверждена запросом к `information_schema`);
поле в сущности `Device` (явный `@Column`) и в `DeviceSecurityReport` (сервер + клиент), сохранение в `DeviceSecurityService`,
`DeviceDTO` (MapStruct), заполнение на устройстве в `SecurityPolicyManager` из `AdminTotpManager.isEnabled(context)`,
бейдж «2FA на устройстве» в карточке панели (`pages/DeviceDetail.tsx` + `types/index.ts`), тест-страж `DeviceSecurityTotpSchemaTest`
(backend `gradlew test` — BUILD SUCCESSFUL), панель `typecheck:all`/`lint`/`build` — без ошибок, APK `masterRelease` собран и установлен на `RF8N90KMN9J`.
**Прогон:** устройство с включённой 2FA прислало отчёт → в БД `security_totp_enabled = true` (`Security report saved: device=test3 …`),
в карточке устройства бейдж «2FA на устройстве: включён». Коммиты: `64ab321`, `af38f6e`.

**Дополнение (2026-12-12, по требованию владельца): §8.1 «колонка в списке» — РЕАЛИЗОВАНО.**
Статус показывается и **колонкой «2FA» в списке устройств** (`components/DevicesTable.tsx`, между «Соответствие» и «Последняя активность»):
«2FA» (emerald) / «нет 2FA» (amber) / «—» (нет данных). Выкачено на прод (образ панели пересобран, safety-тег
`qmdm-frontend:pre_devtotp2fa_col_20261212_033614`), проверено по артефакту: чанк `Devices-C64Krt_y.js` из образа совпадает с локальной сборкой
и отдаётся панелью (`200`, 65 911 Б). Семантика та же: `null` = «устройство не сообщало» (старый APK) → прочерк, а не «выключено».
**Основание:** `plan-totp-stepup.md` §7.3 п.2; структура документа — по скиллу `tech-spec-writer`
(вызван в этой сессии; ГОСТ-комплект не требуется — это внутренняя спецификация фичи).

## 1. Цели и проверяемые требования

| # | Требование | Критерий приёмки |
|---|---|---|
| R1 | Администратор видит, включён ли второй фактор (TOTP) **на устройстве** | в карточке устройства бейдж «2FA клиента: включён / не включён / нет данных» |
| R2 | Значение не выдумывается: приходит **от устройства** | поле в существующем отчёте `DeviceSecurityReport` (R21); старое APK поле не шлёт → `null` = «нет данных» |
| R3 | Контракт — только аддитивный | поле опционально; форма маршрутов не меняется → `api-surface.txt` без диффа |
| R4 | Схему меняет только Flyway | `V49` (nullable-колонка) + явный `@Column(name=…)` + тест-страж |
| R5 | Секреты не утекают | передаётся и хранится **только факт** (`true`/`false`); ни секрета, ни кодов, ни хешей |

## 2. Изменения по слоям (порядок выкатки: БД → backend → панель → APK)

### 2.1. Клиент (Android)
- `json/DeviceSecurityReport` (этот пакет под R8-keep): добавить `Boolean totpEnabled`.
- Заполнение — в `helper/SecurityPolicyManager` (единая точка сбора отчёта G9) из существующего
  `helper/AdminTotpManager.isEnabled(context)`; в лог — только факт (без секрета).
- Отправка — как сейчас (R21, primary → secondary), поле аддитивно; старые серверы его игнорируют.

### 2.2. Backend
- `dto/hmdm/DeviceSecurityReport`: + `Boolean totpEnabled`.
- `model/Device`: + `@Column(name = "security_totp_enabled") private Boolean securityTotpEnabled;`.
- Обработчик отчёта (существующий сервис безопасности устройства): сохранение поля как Boolean
  (недоверенный ввод: любые не-Boolean значения игнорируются — «нет данных»).
- `dto/DeviceDTO`: + `Boolean securityTotpEnabled`.
- `V49__device_security_totp_enabled.sql` — `ALTER TABLE devices ADD COLUMN IF NOT EXISTS
  security_totp_enabled BOOLEAN;` (nullable: `NULL` = устройство не сообщало), с `COMMENT`.
- Тест-страж `DeviceSecurityTotpSchemaTest` (колонка в миграции ↔ явный `@Column`) — по образцу V45.

### 2.3. Панель (React + TS)
- `types/index.ts`: `Device.securityTotpEnabled?: boolean | null`.
- Карточка устройства (`pages/DeviceDetail.tsx`): бейдж в блоке информации —
  `включён` (emerald) / `не включён` (amber) / `нет данных` (gray), с пояснением,
  что это **состояние на устройстве**, а не настройка конфигурации (kill-switch — `adminTotpAllowed`).

## 3. Контракты

| Контур | Изменение |
|---|---|
| Устройства, R21 `POST /rest/devicesecurity/public/{number}` | тело `DeviceSecurityReport` + опциональное `totpEnabled` |
| Панель, `GET /api/devices/{id}` (`DeviceDTO`) | + `securityTotpEnabled` (`true`/`false`/`null`) |
| Форма маршрутов | **не меняется** → `ApiSurfaceSnapshotTest` без диффа (`updateApiSnapshot` не требуется) |

Обновление реестра: `.clinerules/03-api-contracts.md` §3.1 (R21) и §4.2 (`DeviceDTO`).

## 4. Инварианты безопасности

1. Только факт: секрет TOTP, коды и хеши по-прежнему не покидают устройство (ADR-015 §3a.1).
2. **«Нет данных» ≠ «выключено»**: `null` (старое APK) отображается отдельным состоянием и не трактуется нарушением.
3. Значение недоверенное: приводится к Boolean; строки/числа от устройства отбрасываются.
4. Никаких изменений поведения устройства: поле только сообщается.

## 5. Матрица трассируемости

| Требование | Реализация | Метод испытаний | Критерий |
|---|---|---|---|
| R1 | бейдж в карточке устройства | прогон на `RF8N90KMN9J` | при включённой 2FA — «включён», после снятия — «не включён» |
| R2 | поле в R21 → `devices.security_totp_enabled` → `DeviceDTO` | `DeviceSecurityTotpSchemaTest` + прогон | значение появляется после синхронизации отчёта |
| R3 | аддитивные DTO | Contract Guard (`gradlew test`) | дифф `api-surface.txt` пуст |
| R4 | `V49` + явный `@Column` | тест-страж схемы | набор колонок совпадает, `ddl-auto: validate` не падает |
| R5 | только Boolean | ревью + нормализация в сервисе | в логах/аудите нет секретов |

## 6. Команды проверки

```powershell
cd backend;           .\gradlew.bat test
cd qurity-mdm-android;.\gradlew.bat :app:testMasterReleaseUnitTest :app:lintMasterRelease :app:assembleMasterRelease
cd frontend;          npm run typecheck:all; npm run lint; npm run build
```

## 7. План выкатки и откат

1. Backend: бэкап + safety-тег `pre_devtotp_<stamp>` → `docker compose build backend` →
   `up -d --no-deps --force-recreate backend` (напоминание: `--force-recreate` обязателен при правке `.env`;
   `docker-compose.yml` на прод-контуре править **точечно**, не перезаписывать целиком).
2. Панель: `build frontend` → `up -d --no-deps frontend`.
3. APK: `:app:assembleMasterRelease` → `adb install -r` на `RF8N90KMN9J` (Device Owner сохраняется).
4. Прогон: 2FA на устройстве включена → отчёт → бейдж «включён»; снять 2FA (панельный kill-switch
   или админ-панель устройства) → после синхронизации «не включён».
5. **Откат:** образы `pre_devtotp_*` → `up -d --no-deps backend frontend`; миграция V49 аддитивная,
   откат кода её не требует.

## 8. Открытые вопросы — ЗАКРЫТЫ (актуализировано 2026-12-12)

- ~~Показывать ли состояние 2FA **в списке** устройств (колонкой)~~ — **реализовано по требованию владельца**
  (2026-12-12): колонка «2FA» в `components/DevicesTable.tsx` (между «Соответствие» и «Последняя активность»):
  «2FA» (включён) / «нет 2FA» (выключен) / «—» (устройство не сообщало — старый APK). Выкачено на прод
  (safety-тег `qmdm-frontend:pre_devtotp2fa_col_20261212_033614`), проверено по артефакту сборки —
  см. дополнение в шапке этого документа.
