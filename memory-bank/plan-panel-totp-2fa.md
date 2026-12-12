# Tech Spec — Второй фактор (TOTP) для входа в веб-панель (этап 2)

**Версия:** 1.0 · **Дата:** 2026-12-11 · **Статус (актуализировано 2026-12-12): РЕАЛИЗОВАНО, ВЫКАЧЕНО И ПРОВЕРЕНО** (`A1′`, `A4–A11`; см. §9 — что из отложенного осталось)
**Основание:** `adr-016-panel-totp-2fa.md` (§3 решения, §6 **принятые** решения владельца — источник `temp/решение.txt`),
`plan-totp-stepup.md` §7.2; правила `.clinerules/00`–`04`.

> **Связанные документы:** `adr-015-totp-stepup.md` (этап 1, клиент — алгоритм-агностичный `TotpPolicy`),
> `plan-totp-killswitch.md` (этап 1.5 — панельный kill-switch клиента), `.clinerules/03-api-contracts.md` §4.1
> (контракты), `backend/api/api-surface.txt` (Contract Guard).

---

## 1. Цели и проверяемые требования

| # | Требование (проверяемое) | Критерий приёмки |
|---|---|---|
| R1 | Вход в панель для пользователя с включённым TOTP невозможен без кода | `POST /api/auth/login` при верных логине/пароле и `totp_enabled=true` **не возвращает токенов**, а `200 {"status":"TOTP_REQUIRED","challengeId":…}`; доступ без JWT к `/api/**` → `401` |
| R2 | Код проверяется по RFC 6238: SHA-256 (по умолчанию) и SHA-1 (опция), **6 цифр, шаг 30 с, окно ±1** | серверные тесты на **тех же векторах RFC 6238**, что у клиента (`TotpPolicyTest`, 16 векторов), 0 падений |
| R3 | **`ROLE_ADMIN` обязан** иметь 2FA; для `OPERATOR`/`VIEWER` — добровольно | ADMIN без 2FA при верном пароле получает `200 {"status":"TOTP_SETUP_REQUIRED","setupToken":…}` и **не получает** доступа к `/api/**` (полноценной сессии нет); OPERATOR/VIEWER без 2FA входят как раньше |
| R4 | `setupToken` — ограниченный: TTL **10 мин**, доступ **только** к эндпоинтам QR/подтверждения привязки | истечение/повтор → `410 Gone`; с `setupToken` запрос к любому другому `/api/**` → `401` |
| R5 | Одноразовые коды восстановления: **8 кодов по 8 цифр**, формат `XXXX-XXXX` (дефис игнорируется), хранятся **хешами**, каждый действует **один раз** | повторное использование кода → `401`, событие `AUTH_TOTP_FAILED`; после использования код отсутствует в списке; остаток виден в статусе |
| R6 | Replay-guard: принятый код нельзя предъявить повторно | серверный тест: тот же шаг времени второй раз → отказ (`totp_last_step`) |
| R7 | Ограничение попыток: перебор невозможен | у challenge есть счётчик попыток; после **5** неверных кодов challenge уничтожается (`429`), новый вход требует логина/пароля; инцидент в аудите |
| R8 | Fail-closed без ключа шифрования | при пустом `QMDM_TOTP_ENC_KEY`: TOTP-эндпоинты → `503`, секрет не хранится, **и принудительный онбординг не включается** (иначе администраторы потеряли бы доступ к панели) — см. §9 п.1 |
| R9 | Секрет не покидает сервер в открытом виде | в БД только `v1:<iv>:<ciphertext>` (AES-256-GCM); в аудите/DTO/логах секрета и кодов нет |
| R10 | Сброс 2FA **другим** `ROLE_ADMIN` возможен (утеря телефона) | `POST /api/admin/users/{id}/totp/reset` → `totp_enabled=false`, секрет и коды удалены, аудит `AUTH_TOTP_RESET`; попытка сбросить **себя** → `400` |
| R11 | кнопка «Отключить 2FA» недоступна `ROLE_ADMIN` | сервер: `POST /api/auth/totp/disable` для ADMIN → `403`; панель: кнопка скрыта/заблокирована |
| R12 | Коды восстановления выдаются **один раз** и скачиваются без участия сервера | показ только в ответе на `setup/confirm` и `recovery-codes`; «Скачать .txt» формируется в браузере (`Blob`), имя `qmdm-recovery-codes-<username>-YYYY-MM-DD.txt` |
| R13 | Аудит без секретов | события `AUTH_TOTP_OK/FAILED/SETUP/DISABLED/RECOVERY_USED/RESET` в `audit_log`, `details` — только `username`, `reason`, `step`-факт; коды/секреты/хеши не пишутся |
| R14 | Контракт формы API не ломается | `api-surface.txt` — дифф **только добавления**; существующие поля `LoginResponse` сохранены (аддитивность) |

**Что НЕ делается (границы):** печатная вёрстка `@media print`; WebAuthn/passkeys; 2FA для устройств
(это клиентский этап 1/1.5); «мягкие» напоминания и календарная отсечка (`QMDM_TOTP_REQUIRED_FROM` — **отменена**).

---

## 2. Принятые решения (сжато, полное обоснование — ADR-016)

1. **Секрет — личный фактор пользователя**, шифруется на сервере (`QMDM_TOTP_ENC_KEY`, AES-256-GCM).
2. **Поток входа — challenge**, а не «второй запрос с паролем»: пароль проверяется один раз,
   TOTP-проверка идёт отдельным вызовом по короткоживущему идентификатору.
3. **Принудительный онбординг вместо даты:** ADMIN без 2FA при следующем входе обязан настроить 2FA
   (изолированный экран, `setupToken` 10 мин).
4. **`ROLE_ADMIN` не может отключить 2FA** — только «Перепривязать / сменить секрет» (подтверждается
   текущим TOTP-кодом или кодом восстановления); полный сброс — действием другого ADMIN.
5. **Коды восстановления** — 8×8 цифр, `XXXX-XXXX`, одноразовые, показ/скачивание один раз.
6. **Алгоритм совпадает с клиентом** (SHA-256 по умолчанию) — единая реализация логики, проверяемая
   одними и теми же векторами RFC 6238.

---

## 3. Изменения по слоям

### 3.1. БД — Flyway `V47__users_totp.sql` (аддитивно, идемпотентно)

```sql
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_secret_enc      TEXT;
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_enabled         BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_confirmed_at    TIMESTAMP WITHOUT TIME ZONE;
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_recovery_hashes TEXT;
ALTER TABLE users ADD COLUMN IF NOT EXISTS totp_last_step       BIGINT;

CREATE TABLE IF NOT EXISTS totp_challenges (
    id         VARCHAR(36) PRIMARY KEY,
    user_id    VARCHAR(36) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash CHAR(64)    NOT NULL,                  -- SHA-256 (hex) опакового секрета
    purpose    VARCHAR(16) NOT NULL,                  -- LOGIN | SETUP
    attempts   INTEGER     NOT NULL DEFAULT 0,
    used_at    TIMESTAMP WITHOUT TIME ZONE,
    expires_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_totp_challenges_hash ON totp_challenges (token_hash);
CREATE INDEX IF NOT EXISTS ix_totp_challenges_user ON totp_challenges (user_id, purpose);
```

- `totp_recovery_hashes` — хеши SHA-256 (hex, lowercase) **по одному в строке**; использование кода =
  удаление совпавшей строки (одноразовость без лишних колонок).
- `totp_challenges.token_hash` — **сам секрет challenge не хранится** (только хеш) — как у refresh-токенов (V35).
- **Явные `@Column(name = …)`** для каждого нового поля `User` обязательны (иначе Hibernate выведет
  `totpenabled` вместо `totp_enabled` и `ddl-auto: validate` уронит старт — инцидент V39 `mtuV4`).
- Тест-страж: `TotpChallengeSchemaTest` (колонки сущности vs `CREATE TABLE` из файла миграции, БД не нужна) —
  по образцу `ConfigurationApnSchemaTest`.
- Джоб `TotpChallengeCleanupJob` (`@Scheduled 0 5 6 * * *`): удаляет challenge с `expires_at < now() - 1 сутки`
  (новой настройки ретеншена не вводим).

### 3.2. Backend — новые служебные классы (существующих нет: серверного Base32/TOTP/AES в проекте **нет**)

| Класс | Ответственность | Ключевые требования |
|---|---|---|
| `util/TotpPolicy` | Чистая логика RFC 6238/4226 (**без Spring и БД**) | `base32Encode/Decode`, `code(secret, timeSec, stepSec, digits, algorithm)`, `verify(source, code, …, window, lastAcceptedStep)`, `generateSecret(SecureRandom)`, `otpauthUri(...)`, `generateRecoveryCode()` (8 цифр), `normalizeRecoveryCode()` (дефисы/пробелы убираются), `recoveryCodeHash()`, `matchesRecoveryCode()` (constant-time), `secondsOfMillis()`; усечка HOTP — **от последнего байта хеша** (SHA-1 → 19, SHA-256 → 31); окно ±1; replay-guard |
| `security/TotpSecretCipher` | AES-256-GCM для секрета | ключ `qmdm.security.totp.enc-key` (**Base64, 32 байта**); формат `v1:<base64(iv)>:<base64(ct+tag)>`; `encryptionConfigured()`; при пустом/битом ключе TOTP-эндпоинты → **`503`** (fail-closed); ключ/секрет **никогда** не логируются |
| `service/totp/TotpChallengeService` | Опаковые challenge/setup-токены | `SecureRandom(32)` → в БД только SHA-256; TTL **LOGIN 5 мин / SETUP 10 мин**; одноразовость (`used_at`); счётчик попыток (**5**) → challenge уничтожается; единый ответ об отказе (без указания причины) |
| `service/totp/TotpService` | Фасад политики | `status(user)`, `beginSetup(user)` (секрет сохраняется **неподтверждённым**), `confirmSetup(user, code)` → `totp_enabled=true` + `totp_confirmed_at` + выдача **8 кодов восстановления один раз**, `verifyLoginCode(user, code)`, `verifyCodeOrRecovery(user, code)`, `disable(user)`, `reissueRecoveryCodes(user)`, `resetByAdmin(target, actor)`, `recoveryCodesLeft(user)`, `isRequiredFor(user)` (ADMIN ⇒ обязательна) |

### 3.3. Backend — вход, безопасность, аудит

- **`AuthService.login` — ветки строго в этом порядке:** 1) логин+пароль ✅ → 2) `totpEnabled` ⇒
  `TOTP_REQUIRED` + `challengeId`; 3) иначе `ROLE_ADMIN` **и** `cipher.encryptionConfigured()` ⇒
  `TOTP_SETUP_REQUIRED` + `setupToken`; 4) иначе — обычная выдача access+refresh (как сейчас).
  В ветках 2–3 **токены не выдаются**; аудит `AUTH_TOTP_SETUP`/`AUTH_TOTP_FAILED`.
- **`SecurityConfig` не меняется:** `/api/auth/**` уже `permitAll()`; `challengeId`/`setupToken`
  передаются **в теле** (панель ещё не аутентифицирована) и проверяются `TotpChallengeService` —
  новых прав такие запросы не дают. Аутентифицированные TOTP-эндпоинты — обычный JWT (+ `@PreAuthorize`
  по аутентификации), как принято в проекте.
- **Аудит (`AuditService`):** `ACTION_AUTH_TOTP_OK`, `ACTION_AUTH_TOTP_FAILED`, `ACTION_AUTH_TOTP_SETUP`,
  `ACTION_AUTH_TOTP_DISABLED`, `ACTION_AUTH_TOTP_RECOVERY_USED`, `ACTION_AUTH_TOTP_RESET`;
  `entityType = ENTITY_USER`; `details` — только `username`, `reason`, факт шага (без кодов/секретов/хешей).
- **Ошибки:** локальная обработка в `AuthController` (`{"error": …}` для `login`/`login/totp`,
  `{"message","status"}` для остального) + `ResponseStatusException` **со своими кодами**
  (`02 §3.7`): `400` — невалидные данные; `401` — неверный код; `403` — политика запрещает
  (ADMIN не может отключить); `410` — истёкший/использованный challenge; `429` — попытки исчерпаны;
  `503` — нет ключа шифрования.
- **DTO (`dto/auth/`; наружу — только DTO, сущности не сериализуются):**

| DTO | Поля |
|---|---|
| `TotpChallengeResponse` | `status` (`TOTP_REQUIRED`\|`TOTP_SETUP_REQUIRED`), `challengeId`\|`setupToken`, `expiresAt` (epoch ms) |
| `TotpLoginRequest` | `challengeId` (`@NotBlank`), `code` (`@NotBlank`; 6 цифр TOTP **или** 8 цифр кода восстановления) |
| `TotpSetupResponse` | `secretBase32`, `otpauthUri`, `expiresAt` |
| `TotpSetupConfirmRequest` | `setupToken`, `code` (`@Pattern` 6 цифр), `savedRecoveryCodes` (**обязательно `true`**) |
| `TotpSetupConfirmResponse` | `recoveryCodes: List<String>` (8×`XXXX-XXXX`, **показ один раз**) |
| `TotpStatusResponse` | `enabled`, `confirmedAt`, `recoveryCodesLeft`, `requiredForRole`, `encryptionConfigured` |
| `TotpCodeRequest` | `password`, `code` (для `disable`/`rebind`) |
| `TotpRecoveryReissueResponse` | `recoveryCodes: List<String>` (показ один раз) |

- **`LoginResponse` — аддитивно:** добавляется `status` (nullable). Существующие поля (`token`,
  `refreshToken`, `username`, `email`, `roles`) **не меняются** (R14).

### 3.4. Панель (React + TS, строгая типизация, без `any`)

| Артефакт | Что делает |
|---|---|
| `types/index.ts` | `AuthChallengeStatus`, `TotpChallengeResponse`, `TotpStatus`, `TotpSetupPayload`; `LoginResponse` → union с опциональным `status`; `PanelUser` + `totpEnabled?` |
| `contexts/auth.ts`, `AuthContext.tsx` | `login()` возвращает дискриминированный union `LoginOutcome = {kind:'session'} \| {kind:'totp', challengeId, expiresAt} \| {kind:'setup', setupToken, expiresAt}`; `completeTotpLogin(code)`, `startTotpSetup()`, `confirmTotpSetup(code, saved)`, `finishSetup(response)`. **challengeId/setupToken — только в памяти** (не в `localStorage`) |
| `api/auth.ts` (новый) | `/api/auth/login/totp`, `/api/auth/totp/**`; хуки React Query: `['totp','status']`; мутации `disable`, `rebind`, `reissueRecoveryCodes` |
| `api/users.ts` | мутация `resetUserTotp(id)` |
| `App.tsx` | `/login` — второй шаг внутри страницы; `/totp-setup` — **вне** `MainLayout` (как `/login`); `/profile` под `ProtectedRoute` |
| `pages/Login.tsx` | шаг 2: ввод 6 цифр; ссылка «использовать код восстановления» (8 цифр) |
| `pages/Profile.tsx` (новый) | «Профиль → Безопасность»: статус (`TotpStatusResponse`), «Включить 2FA», «Перепривязать / сменить секрет», «Перевыпустить коды», «Отключить 2FA» (**только не-ADMIN**; для ADMIN — нет кнопки + пояснение «обязательна для администратора»); диалоги — нативные `<dialog>` + `hooks/useModalDialog` |
| `pages/TotpSetup.tsx` (новый) | Изолированный экран (без бокового меню): QR из `otpauthUri` (библиотека `qrcode` уже в бандле — `vite.config.ts`/`manualChunks`), секрет **скрыт до «Показать»** (без дублирования в `content-desc`), поле 6-значного кода, после подтверждения — моноширинный блок 8 кодов + «Скопировать все» + «Скачать .txt» (`Blob` + `URL.createObjectURL`, имя `qmdm-recovery-codes-<username>-YYYY-MM-DD.txt`) + **обязательный** чекбокс «Я сохранил коды восстановления» |
| `pages/admin/Users.tsx` | кнопка «Снять 2FA» (ADMIN) с подтверждением и предупреждением (пользователь настроит 2FA при следующем входе); после успеха — инвалидация `['users']`/`['audit']` |
| `layouts/MainLayout.tsx` | пункт меню «Профиль» (+ бейдж-подсказка для не-ADMIN, если 2FA не настроена) |

**Ограничения панели (обязательно):** опасные действия (отключение/сброс/перевыпуск) — с подтверждением
и вводом пароля/кода (`04 §3`); секреты и коды **никогда** не логируются и не попадают в `localStorage`
(только в памяти вкладки); `authToken`/`refreshToken` — существующий механизм (`api/tokens.ts`) без изменений.

---

## 4. Контракты (контур панели `/api/**`; реестр — `.clinerules/03-api-contracts.md` §4.1/§4.7)

| # | Метод | Путь | Запрос | Ответ | Доступ | Коды |
|---|---|---|---|---|---|---|
| A1′ | POST | `/api/auth/login` (**изменён**) | `LoginRequest` | `LoginResponse` (токены) **или** `TotpChallengeResponse` | публичный | `200`; `401`/`403` как сейчас; при ADMIN без 2FA и настроенном ключе — `200` + `status=TOTP_SETUP_REQUIRED` |
| A4 | POST | `/api/auth/login/totp` | `TotpLoginRequest` | `LoginResponse` (токены) | публичный (challenge) | `200`; `401` — неверный код; `410` — challenge истёк/использован; `429` — попытки исчерпаны; `503` — нет ключа |
| A5 | POST | `/api/auth/totp/setup` | `{setupToken}` | `TotpSetupResponse` | публичный (setup-токен) | `200`; `410`; `503` |
| A6 | POST | `/api/auth/totp/setup/confirm` | `TotpSetupConfirmRequest` | `TotpSetupConfirmResponse` (**коды один раз**) | публичный (setup-токен) | `200`; `400` — не подтверждено `savedRecoveryCodes`; `401` — неверный код; `410` |
| A7 | GET | `/api/auth/totp/status` | — | `TotpStatusResponse` | аутентифицированный | `200` |
| A8 | POST | `/api/auth/totp/disable` | `TotpCodeRequest` | `TotpStatusResponse` | аутентифицированный; **`403` для `ROLE_ADMIN`** | `200`; `401` — код не принят; `403` — политика |
| A9 | POST | `/api/auth/totp/rebind/start` | `TotpCodeRequest` (пароль + текущий код/код восстановления) | `TotpSetupResponse` | аутентифицированный | `200`; `401`; `410` — старый setup-токен не нужен (новый выдаётся) |
| A10 | POST | `/api/auth/totp/recovery-codes` | `TotpCodeRequest` | `TotpRecoveryReissueResponse` | аутентифицированный | `200`; `401`; `409` — 2FA не включена |
| A11 | POST | `/api/admin/users/{id}/totp/reset` | — | `UserDto` (`totpEnabled=false`) | **`ROLE_ADMIN`** (`/api/admin/**`) + аудит | `200`; `400` — попытка сбросить **себя**; `404` — нет пользователя |

- **Пример ветвлений `POST /api/auth/login`:** `{"status":"TOTP_REQUIRED","challengeId":"<43 симв.>","expiresAt":…}`
  · `{"status":"TOTP_SETUP_REQUIRED","setupToken":"<43 симв.>","expiresAt":…}` · обычный ответ с токенами
  (**без** поля `status`) — аддитивно, старая панель продолжает работать.
- **`setupToken`/`challengeId` — секреты момента**: не логируются, в БД только SHA-256-хеш, сроки
  LOGIN 5 мин / SETUP 10 мин, одноразовые.
- **Contract Guard:** маршруты A4–A11 — **только добавления**; после реализации обязательна
  перегенерация `backend/api/api-surface.txt` (Gradle-задача `updateApiSnapshot`) с диффом
  «добавлено, удалённых нет» и обновлением §4.1/§4.7 реестра `03-api-contracts.md`.
- **Переменная окружения:** `QMDM_TOTP_ENC_KEY` (Base64, 32 байта) — добавляется в `.env.example`
  (с пояснением «сгенерируйте: `openssl rand -base64 32`»), в `docker-compose.yml`
  (**имя без значения**, значение — только в `.env` контура) и в `04-security-mdm.md` §4/§8.
  Пустое значение = TOTP выключен «глобально» (R8), принудительный онбординг не срабатывает.

---

## 5. Инварианты безопасности (наивысший приоритет — `04-security-mdm.md`)

1. **Секрет и коды — не в логи, не в DTO-логи, не в аудит, не в сообщения об ошибках** (§1.2).
   В панели — только в памяти вкладки; в `localStorage` **не попадают** ни секрет, ни коды,
   ни `challengeId`/`setupToken`.
2. **Fail-closed по ключу** (R8) + **fail-open по доступности**: без `QMDM_TOTP_ENC_KEY` TOTP не работает,
   но **вход в панель не блокируется** (иначе администраторы потеряли бы доступ).
3. **Одноразовость всего:** challenge/setup-токены (в БД — только хеш), коды восстановления
   (использованный удаляется), replay-guard по шагу времени.
4. **Ограничение попыток** (5) на challenge; инцидент — в аудите; **без различия причин** в ответе.
5. **Опасные операции — только с подтверждением** (`§3`): `disable`, `rebind`, `recovery-codes`,
   `admin reset` (подтверждение + предупреждение о последствиях в UI).
6. **`ROLE_ADMIN` не может снять 2FA сам** (R11): только перепривязка/смена секрета; сброс — другим ADMIN (R10).
7. **Constant-time сравнение** кодов/хешей/токенов (`MessageDigest.isEqual`, §5.4).
8. **Криптография:** AES-256-GCM + `SecureRandom` IV; пароли — BCrypt; транспорт — HTTPS (без новых исключений).
9. **Публичная поверхность не расширяется:** новых `permitAll()` нет; `setupToken` не даёт прав
   ни на что, кроме A5/A6.

## 6. Матрица трассируемости

| Требование | Реализация | Метод испытаний | Критерий |
|---|---|---|---|
| R1 | ветка 2 `AuthService.login` + A1′ | `AuthTotpPolicyTest` (unit) + ручной вход на стенде (Aegis) | без кода токенов нет, ответ `TOTP_REQUIRED` |
| R2 | `util/TotpPolicy` | `TotpPolicyTest` — **16 векторов RFC 6238** (SHA-1/SHA-256) | 0 падений |
| R3 | ветка 3 + `TotpService.isRequiredFor` | `TotpRolePolicyTest` (unit) + ручной вход ADMIN | ADMIN без 2FA → `TOTP_SETUP_REQUIRED`; OPERATOR — обычный вход |
| R4 | `TotpChallengeService` (`purpose=SETUP`, 10 мин) | `TotpChallengeServiceTest` | `410` на повтор/истечение; иные пути недоступны |
| R5 | `confirmSetup`/`verifyCodeOrRecovery` (8×8 цифр, хеши) | `TotpRecoveryCodeTest` (формат, дефис, одноразовость) | повтор → `401`; остаток уменьшается |
| R6 | `User.totpLastStep` + `TotpPolicy.verify(..., lastAcceptedStep)` | `TotpReplayGuardTest` | повтор шага → отказ |
| R7 | `attempts` в `totp_challenges` | `TotpAttemptsTest` | 5-я неудача → challenge уничтожен (`429`) |
| R8 | `TotpSecretCipher.encryptionConfigured()` | `TotpSecretCipherTest` (пустой/битый ключ) | `503`; принудительный онбординг не срабатывает |
| R9 | `TotpSecretCipher` (`v1:iv:ct`) | тот же тест (round-trip, секрет не попадает в `toString`) | в БД только шифротекст |
| R10 | `TotpService.resetByAdmin` + A11 | `TotpAdminResetTest` | `totp_enabled=false`, аудит `AUTH_TOTP_RESET`; self → `400` |
| R11 | `403` в A8 + UI `Profile.tsx` | `TotpAdminResetTest` + проверка UI | ADMIN не может отключить |
| R12 | A6/A10 + `TotpSetup.tsx` | стенд: скачивание `.txt` (имя, содержимое), повторный показ недоступен | коды — один раз, файл формируется локально |
| R13 | новые константы `AuditService` | `AuditServiceTotpTest` | кодов/секретов в `details` нет |
| R14 | аддитивные DTO + снимок API | `ApiSurfaceSnapshotTest` (Contract Guard) | дифф — только добавления |

## 7. Команды проверки

```powershell
cd backend;  .\gradlew.bat test                  # включает Contract Guard (ApiSurfaceSnapshotTest)
cd backend;  .\gradlew.bat updateApiSnapshot     # при осознанном изменении формы API (дифф в ревью)
cd frontend; npm run typecheck:all; npm run lint; npm run build
# ключ шифрования (значение — только в .env контура, в git не попадает):
#   openssl rand -base64 32
```

**Ручной прогон на стенде (обязателен, `00 §3`):** вход ADMIN → принудительный онбординг по QR
(реальный **Aegis**), сохранить 8 кодов; выход → вход (пароль → код) ✅; вход по **коду восстановления** ✅
(и код сгорел); перевыпуск кодов; сброс 2FA другому пользователю из `admin/users`; OPERATOR —
включение/отключение добровольно; VIEWER — вход без 2FA.

## 8. План выкатки и откат

1. **Секрет окружения — первым шагом:** задать `QMDM_TOTP_ENC_KEY` в `.env` боевого контура
   (значение — не выводить, не коммитить; проверяется только факт наличия).
2. **Backend** (`qmdm@10.79.1.182:/home/qmdm/QMDM`, docker без sudo): бэкап затрагиваемых файлов +
   safety-теги `pre_paneltotp_<stamp>` → `docker compose build backend` → `up -d --no-deps backend`
   → пост-проверки: `healthy`, **Flyway 46 → 47**, `/api/**` анонимно → `401`,
   `POST /api/auth/login` отвечает по новому контракту.
3. **Панель:** пересборка frontend → `up -d --no-deps frontend` → панель `200`; для не-ADMIN вход
   работает как раньше (проверить до включения онбординга).
4. **Прогон владельцем — обязателен** (см. §7): онбординг касается **его собственной** учётной записи —
   предупредить заранее (нужен телефон с Aegis и место для сохранения кодов).
5. **Откат:** образы `pre_paneltotp_*` → `up -d --no-deps backend frontend`. Миграция V47 аддитивная,
   откат кода её не требует. **`QMDM_TOTP_ENC_KEY` нельзя «потерять»**: без него секреты не расшифруются —
   ключ хранится вместе с бэкапом БД (иначе включённые 2FA придётся сбрасывать вручную).

## 9. Вопросы при старте реализации — статус на 2026-12-12

*(п.1 — реализовано как рекомендовано; п.2 — отложено осознанно (требует изменения модели `users`); п.3 — реализовано; п.4 — остаётся бэклогом)*

1. **Клапан доступности:** при пустом `QMDM_TOTP_ENC_KEY` принудительный онбординг **не** включается
   (R8) — рекомендация SPEC; жёсткий вариант рискует запереть администраторов в день выкатки.
2. **Блокировка учётной записи по TOTP не вводится:** в текущем коде серверной блокировки нет
   (только `enabled`), поэтому лимит реализован на **challenge** (5 попыток). Полноценный «lock account» —
   отдельная задача (изменение модели `users`).
3. ~~**Бейдж «2FA: вкл/выкл»** в списке `admin/users`~~ — **реализовано** (2026-12-12): бейдж «2FA вкл/выкл»
   и кнопка «Снять 2FA» (только для учёток с включённой 2FA и не для себя) — `components/users/UsersTable.tsx`.
4. **Ротация `QMDM_TOTP_ENC_KEY`** (перешифрование секретов) — бэклог; префикс `v1:` в формате
   оставлен именно под это.

## 10. Порядок работ и оценка (2–3 дня)

| # | Шаг | Оценка |
|---|---|---|
| 1 | `V47` + сущность/репозитории + тест-страж схемы | 2 ч |
| 2 | `util/TotpPolicy` + `security/TotpSecretCipher` + тесты RFC 6238 | 4 ч |
| 3 | `TotpChallengeService` + `TotpService` + аудит + тесты (TTL/попытки/replay/одноразовость) | 6 ч |
| 4 | Контур API (A1′/A4–A11) + DTO + `updateApiSnapshot` | 4 ч |
| 5 | Панель: `api/auth.ts`, `AuthContext` (union-outcome), `/login` шаг 2, `/totp-setup`, `/profile`, `admin/users` | 8 ч |
| 6 | Правила (`03`, `01`/`04`), Memory Bank, выкатка + прогон | 4 ч |

**Definition of Done:** backend `gradlew test` (включая Contract Guard) ✅; панель `typecheck:all`/`lint`/`build` ✅;
выкатка на прод с **Flyway 47** ✅; ручной прогон владельцем (онбординг по Aegis, вход по коду и по коду
восстановления, сброс 2FA другим ADMIN) ✅; матрица трассируемости §6 закрыта.


