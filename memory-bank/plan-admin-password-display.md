# План реализации: показ производного пароля администратора устройства в панели

> **Статус:** ✅ **РЕАЛИЗОВАНО И ВЫКАЧЕНО НА ПРОД (2026-12-17, 20:55).** Новый маршрут панели **D20**
> `GET /api/devices/{deviceId}/admin-password` (`device:write` + аудит), DTO
> `DeviceAdminPasswordDto`, чистая политика `AdminPasswordPolicy` (+ JVM-тесты),
> карточка `AdminPasswordCard` в `DeviceDetail`. **Миграций БД нет** (значение не хранится).
> **Тип:** внутренний Tech Spec (скилл `tech-spec-writer`, режим **В**).
> **Область:** backend (`service/security/**`, `dto/`, `DeviceController`), панель
> (`api/`, `components/devices/`, `pages/DeviceDetail.tsx`), правила/контракт.
> **Связанные документы:** `.clinerules/03-api-contracts.md` (§4.2 D20), `.clinerules/04-security-mdm.md`
> (§1.2 секреты в логах, §6 разграничение доступа, §7 аудит), `.clinerules/01-android-client.md`
> (§2.21/§2.22 — пароль администратора), `.clinerules/06-frontend-modern-web.md` (§2, §3),
> `memory-bank/adr-025-admin-password-display.md`.

---

## 1. Задача

Администратору парка нужно **видеть в карточке устройства пароль, которым реально можно войти
в админ-панель устройства**, когда в конфигурации не задан онлайн-пароль: на «чистом»
офлайн-устройстве действует **производный** пароль (`AdminPasswordManager.deriveDefault`), но он
нигде не отображается — входить приходится «наугад». Требуется показать это значение в панели
**честно**: с указанием источника, с предупреждением о приоритетах паролей и без ложного
впечатления, что это единственный возможный пароль.

---

## 2. Контекст «as-is» (проверено по коду)

| Слой | Файл | Что было |
|---|---|---|
| Android | `helper/AdminPasswordManager.deriveDefault(identity)` | Производный пароль: `serial → IMEI → deviceId`, последние 6 цифр; при нехватке цифр — fallback на цифры `SHA-256(salt + identity)`; salt `"QMDM-ADMIN-OFFLINE-V1:"` |
| Android | `helper/AdminPasswordManager.verify` | Приоритет: онлайн (конфигурация) → локальный override → производный. `MAX_ATTEMPTS=5`, `LOCKOUT_MS=5 мин` |
| Android | `util/DeviceInfoProvider` | `getSerialNumber()` → `info.serial` (тот же источник, что у `resolveIdentity`) |
| Backend | `service/DeviceService.reportedIccids` | Образец разбора `devices.info` (JSONB) через `ObjectMapper` + `DeviceInfo` |
| Backend | `mapper/ServerConfigMapper` | `password` мапится неявно: `Configuration.password` → `ServerConfig.password` (единственный источник онлайн-пароля) |
| Backend | `service/ConfigurationService` | `configuration.password` = `sha256Hex(plain).toUpperCase()` (или MD5 legacy) |
| Backend | `service/profile/ProfileFieldRegistry` | Поля `password` **нет** (только `passwordMode`/`passwordMinLength`/`passwordExpirationDays`/`passwordReset`) ⇒ профили онлайн-пароль не задают |
| Панель | `pages/DeviceDetail.tsx`, `components/devices/SimBindingCard.tsx` | Образец карточки: `bg-surface`, права `canWrite`, предупреждения текстом |

**Факт прогона (`activeContext.md` §0.0.121, 2026-12-05):** на `RF8N90KMN9J` производный пароль
`597853` был **отклонён** — в конфигурации задан онлайн-пароль ⇒ показывать производное значение
как «пароль» **нельзя** без оговорки о приоритете.

## 3. Канон алгоритма (и расчёт для `RF8N90KMN9J`)

```
salt      = "QMDM-ADMIN-OFFLINE-V1:"
identity  = serial → IMEI → deviceId     (первое «пригодное»: непустое и не "unknown")
digits    = identity без нецифровых символов
если len(digits) >= 6:  результат = последние 6 цифр
иначе:                  результат = последние 6 цифр от (digits + цифры SHA-256(salt + identity))
```

| Шаг | Значение |
|---|---|
| identity | `RF8N90KMN9J` |
| digits | `8909` (4 < 6 → ветка fallback) |
| SHA-256(salt+identity) | `57641bf2206a113c943ebaf8ec81825a66b930008725b8d69dbb7323859785a3` |
| цифры хеша | `5764122061139438818256693000872586973238597853` |
| combined | `8909…38597853` |
| **результат** | **`597853`** |

Паритет подтверждён независимым расчётом и клиентским тестом (`IMEI-123456789012 → 789012`).

---

## 4. Решение (вариант A, ADR-025)

Вычисление — **на сервере** (Java рядом с клиентским кодом ⇒ паритет проще держать), выдача —
**отдельным эндпоинтом** с правами и аудитом; панель показывает значение за маской с
«Показать»/«Скопировать» и **обязательными оговорками**.

Отклонено: (B) расчёт на фронтенде — дублирование алгоритма в TS, нет аудита/гейта; (C) поле в
`DeviceDTO` — креденшел уехал бы в **списочный** `GET /api/devices` без аудита; (D) отчёт устройства —
креденшел пошёл бы с устройства на сервер.

---

## 5. Контракт API (D20)

`GET /api/devices/{deviceId}/admin-password` → `200 DeviceAdminPasswordDto`; право `device:write`
(ADMIN/OPERATOR, **не VIEWER**); `404` — устройство не найдено. Аудит `EXPORT`/`DEVICE`
(`details = {purpose:"admin-password"}`), **значение в аудит и логи не пишется**.

| Поле DTO | Тип | Смысл |
|---|---|---|
| `deviceId` | String | номер устройства |
| `identitySource` | String | `SERIAL` \| `IMEI` \| `DEVICE_ID` \| `NONE` — от чего посчитано |
| `identity` | String? | само значение identity (то, что уже видно в карточке) |
| `derivedPassword` | String? | 6 цифр либо `null` (identity нет) |
| `onlinePasswordSet` | Boolean | задан ли онлайн-пароль в конфигурации устройства |
| `effectiveSource` | String | `ONLINE` \| `DERIVED` \| `NONE` — какой пароль действует на устройстве |
| `warning` | String? | оговорки (override не виден серверу; identity не от serial) |

Форма маршрутов меняется **добавлением** ⇒ `api-surface.txt` перегенерировать (`updateApiSnapshot`).

## 6. Backend

| Артефакт | Назначение |
|---|---|
| `service/security/AdminPasswordPolicy` | Чистая логика: `resolveIdentity(serial, imei, deviceId)`, `firstUsable(a,b)`, `deriveDefault(identity)` — 1:1 с клиентом |
| `service/security/AdminPasswordService` | Читает устройство, разбирает `device.info` (`serial`/`imei`), проверяет `configuration.password`, собирает DTO и предупреждение |
| `dto/DeviceAdminPasswordDto` | Контракт ответа (см. §5) |
| `controller/DeviceController` | `GET /{deviceId}/admin-password` (`device:write`) + аудит `EXPORT`/`DEVICE` |

## 7. Панель

| Артефакт | Назначение |
|---|---|
| `types/index.ts` → `DeviceAdminPassword` | Тип слово-в-слово с Java DTO |
| `api/deviceAdminPassword.ts` | Хук `useDeviceAdminPassword(deviceId, enabled)` (React Query) |
| `components/devices/AdminPasswordCard.tsx` | Карточка: источник identity, состояние (`ONLINE`/`DERIVED`), значение за маской + «Показать»/«Скопировать», предупреждение |
| `pages/DeviceDetail.tsx` | Подключение карточки (рядом с `SimBindingCard`) |

## 8. Безопасность (см. §8.1-§8.5 в `04-security-mdm.md`)

Значение выдаётся только `device:write`, аудируется, в логи/аудит не пишется. Панель обязана
показать приоритеты (онлайн/override). Честная граница: `serial` виден VIEWER ⇒ значение
**вычислимо**; гейт — гигиена, не криптозащита (ADR-025 §3).

## 9. Тесты и валидация

| Проверка | Команда |
|---|---|
| Backend (векторы `597853`, `789012`, короткие цифры, null/`unknown`, правило `unknown`-serial) | `cd backend; .\gradlew.bat test` |
| Снимок контракта (дифф — только добавление) | `.\gradlew.bat updateApiSnapshot` |
| Панель | `cd frontend; npm run typecheck:all; npm run lint; npm run build` |
| Живая проверка | карточка устройства на прод-контуре |

## 10. Выкатка (правило 8 `00-project-rules.md`)

Выкатывается 10 файлов (список — `FILES` в `temp/adminpwd/deploy.py`): 5 backend
(`DeviceAdminPasswordDto`, `AdminPasswordPolicy`, `AdminPasswordService`, `DeviceController`,
`AdminPasswordPolicyTest`), `backend/api/api-surface.txt`, 4 frontend (`types/index.ts`,
`api/deviceAdminPassword.ts`, `components/devices/AdminPasswordCard.tsx`, `pages/DeviceDetail.tsx`).

```powershell
# 1) бэкап исходников + safety-теги pre_adminpwd_<stamp> + scp + md5-сверка
python C:\qmdm\temp\adminpwd\deploy.py
# 2) на сервере (или через deploy.py, если расширить его сборкой):
cd /home/qmdm/QMDM
docker compose up -d --build --no-deps backend    # ~3-5 мин
docker compose up -d --build --no-deps frontend   # ~3-5 мин
# 3) пост-проверка
ssh -i C:\qmdm\.ssh\id_ed25519 qmdm@10.79.1.182 'bash -s' < C:\qmdm\temp\adminpwd\prodcheck.sh
```

Ожидаемо после выкатки: `qmdm-backend (healthy)`, `GET /api/devices/test3/admin-password` без токена → **401**,
`GET /api/device-logs/levels` без токена → **401**, панель `200`, в собранном чанке `DeviceDetail-*.js`
присутствует строка `admin-password`. Миграций нет ⇒ откат кода **не** требует отката схемы
(откат образов — по safety-тегам `qmdm-{backend,frontend}:pre_adminpwd_*`).

> ✅ **ВЫПОЛНЕНО 2026-12-17, 20:55–20:56.** Бэкап `/home/qmdm/backups/pre_adminpwd_20261217-205515`,
> safety-теги `qmdm-{backend,frontend}:pre_adminpwd_20261217-205515`, md5 10/10 совпал,
> `BE_EXIT=0` / `FE_EXIT=0`, `qmdm-backend (healthy)`, D20 без токена → **401**, старый маршрут → **401**,
> чанк `DeviceDetail-DIV4kpzl.js` в прод-образе содержит `admin-password` (хеш = локальной сборке).
> Для `test3` (`serial=RF8N90KMN9J`, `online_password_set=true`) ожидаемо: `derivedPassword=597853`,
> `effectiveSource=ONLINE`. **Остаток:** визуальный клик-сквозной тест под логином администратора
> (пароль для входа в админ-панель устройства = `597853`). Откат — по тегам `pre_adminpwd_*` (миграций нет).

## 11. Ограничения

- Производный пароль действует **только** при отсутствии онлайн-пароля и локального override.
- Identity может быть взята не от serial (если serial не сообщён) — UI показывает источник.
- Смена `serial`/IMEI/`deviceId` (перепрошивка, сброс) меняет значение.
- Профили устройств онлайн-пароль **не** задают (`ProfileFieldRegistry` без `password`) ⇒ флаг
  `onlinePasswordSet` берётся из конфигурации; при будущем добавлении поля в профили — учесть.


