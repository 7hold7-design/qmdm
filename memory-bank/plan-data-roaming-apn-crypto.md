# План: передача данных в роуминге, отключение Wi-Fi и шифрование APN в QR

> **Статус:** ✅ **РЕАЛИЗОВАНО И ВЫКАЧЕНО (2026-12-22).** Миграция **V61** применена.
> Итерация 7 (уточнение сценария владельца): **роуминг перенесён в QR-bootstrap** — сервер MDM
> (`qmdm.qrity.kz`) доступен только через APN, значит «роуминг приедет с конфигурацией» не работает;
> теперь ключ `kz.qurity.mdm.DATA_ROAMING` идёт в QR, клиент применяет порядок
> **роуминг → APN → выключение Wi-Fi** (Wi-Fi гасится **только если APN реально записан**, иначе
> в логе `Wi-Fi left on: APN was not applied, keeping the only available link`).
> Проверки: backend `QrProvisioningServiceTest` **22/22**; Android `testMasterReleaseUnitTest` +
> `assembleMasterRelease` (APK 3 155 610 Б) — BUILD SUCCESSFUL; панель `typecheck:all`/`lint`/`build` — 0.
> Выкатка: теги `pre_qrapn_20261222-120159-{backend,frontend}`; прод-чанк `GroupQr-BUIQZXud.js`
> (**md5 `6c8b6f6c…` = локальной сборке**); APK установлен на `RF8N90KMN9J`.
> **Осталось (владелец):** сквозной прогон на «чистом» устройстве по новому QR — см. §6.
> **Тип:** внутренний Tech Spec (скилл `tech-spec-writer`, режим **В**).
> **Область:** backend (миграция **V61**, `Configuration`/DTO/`ServerConfigMapper`), Android-клиент
> (`ServerConfig`, применение `Settings.Global.DATA_ROAMING`, `QrApnCrypto`), панель (2 переключателя).
> **Связанные:** `.clinerules/03-api-contracts.md` (§4.3, §4.15), `.clinerules/01-android-client.md`
> (§2.26 «читать обратно»), `memory-bank/plan-samsung-debloat.md` §9.1 (allowlist DO),
> `memory-bank/plan-qr-apn.md` (APN в QR), `.clinerules/04-security-mdm.md` (§3b: обфускация ≠ защита).

## 1. Задача (запрос владельца)

1. **Включение передачи данных в роуминге** (нужно для SIM, у которых данные доступны только в роуминге).
2. **Отключать Wi-Fi, когда активны APN и роуминг** — чтобы устройство работало через мобильную сеть
   (Wi-Fi «перехватывает» трафик и HTTPS-проверка/маршрут уходят не туда).
3. **Передавать APN в QR в зашифрованном виде** — QR печатают и фотографируют; пароль APN в открытом
   JSON виден любому сканеру.

## 2. Решения

### 2.1. Роуминг — два явных флага конфигурации, а не скрытая логика

| Поле | Панель | Уходит устройству | Что делает клиент |
|---|---|---|---|
| `allowDataRoaming` | «Передача данных в роуминге» | `ServerConfig.allowDataRoaming` | `DevicePolicyManager.setGlobalSetting(DATA_ROAMING, "1"/"0")` + **чтение обратно** и `WARN` при расхождении |
| `turnOffWifiWithApn` | «Отключать Wi-Fi при активном APN и роуминге» | *(в устройство не уходит отдельно)* | **сервер** выводит `ServerConfig.wifi = false`, когда флаг включён **и** `apnOverrideEnabled` **и** `allowDataRoaming`; иначе значение `wifi` — как задано в конфигурации |

**Почему так.** `data_roaming` **входит** в `GLOBAL_SETTINGS_ALLOWLIST` (DO) — проверено по AOSP
(`plan-samsung-debloat.md` §9.1), поэтому вызов допустим. `wifi_on` — в `GLOBAL_SETTINGS_DEPRECATED`
(тихий `return`), поэтому Wi-Fi гасим **существующим** путём проекта: `config.wifi` →
`StatusControlService` → `WifiManager.setWifiEnabled(false)`. Нового клиентского кода для Wi-Fi не
нужно, и поведение остаётся **обратимым** (выключили флаг — Wi-Fi снова по конфигурации).

### 2.2. Шифрование APN в QR — AES-256-GCM на общем секрете, честно как обфускация

- Формат значения: `enc:v1:<base64url(IV ‖ ciphertext+tag)>`; ключ = `SHA-256(sharedSecret + "qmdm-apn-v1")`
  (32 байта), IV — 12 случайных байт `SecureRandom` на каждую сборку payload.
- Общий секрет — уже существующий контурный (`QMDM_SHARED_SECRET` = `REQUEST_SIGNATURE`), новых ключей
  и их распространения не требуется.
- Совместимость: значение **без** префикса `enc:v1:` читается как раньше (открытый JSON) — старые QR и
  старые APK продолжают работать; новый клиент понимает оба вида.
- **Обе стороны терпимы:** не удалось расшифровать/разобрать → APN не применяется + `WARN`
  (провижининг не должен падать из-за испорченного extra-поля).
- **Ограничение (фиксируется в правилах):** ключ лежит внутри APK, поэтому это **обфускация**
  (QR нельзя прочитать телефонной камерой/сканером), а не защита от того, кто разберёт APK
  (`.clinerules/04-security-mdm.md` §3b). Пароль APN по-прежнему не логируется и не возвращается панели.

## 3. Контракт

| Элемент | Где | Значение |
|---|---|---|
| Миграция | `V61__configuration_roaming_wifi.sql` | `configurations.allow_data_roaming BOOLEAN`, `configurations.turn_off_wifi_with_apn BOOLEAN` (оба nullable, дефолт `false`) |
| DTO панели | `ConfigurationRequest`/`ConfigurationResponse` | + `allowDataRoaming`, `turnOffWifiWithApn` |
| Контур устройства | `dto/hmdm/ServerConfig` | + `allowDataRoaming` (`Boolean`); `wifi` — **вычисляется** (см. §2.1) |
| Маппер | `ServerConfigMapper` | производный `wifi` при `turnOffWifiWithApn && apnOverrideEnabled && allowDataRoaming` |
| QR-ключ | `kz.qurity.mdm.APN` | `enc:v1:<base64url>` (либо открытый JSON — обратная совместимость) |
| `api-surface.txt` | — | **без диффа** (только поля DTO) |

## 4. Проверки

- backend: `ServerConfigMapper`-тест производного `wifi` (4 комбинации), `ApnQrCipherTest` (round-trip,
  неверный ключ → ошибка, «мусор» → ошибка), `QrProvisioningServiceTest` — ключ в QR зашифрован
  (начинается с `enc:v1:`) и **не содержит** пароль в открытом виде.
- клиент: `QrApnCryptoTest` (JVM: расшифровка вектора, битый ввод → пусто), `QrApnPolicyTest` (оба
  формата), сборка release + lint.
- панель: `typecheck:all`/`lint`/`build`.
- **прогон на `RF8N90KMN9J`:** выставить флаги в конфигурации устройства → синхронизация →
  `adb shell settings get global data_roaming` = `1` (и `0` после снятия флага); при включённых
  APN+роуминге — `config.wifi=false` доводит Wi-Fi до выключенного состояния; в логе клиента нет
  `WARN data_roaming not applied`.
- выкатка: backend → панель → APK; теги `pre_*`, бэкапы; прогон.

## 5. Матрица трассируемости

| Требование | Реализация | Проверка | Критерий |
|---|---|---|---|
| Данные в роуминге включаются флагом | `Utils.applyDataRoaming` + `ServerConfig.allowDataRoaming` | прогон + чтение обратно | `settings get global data_roaming` = `1`, в логе нет `WARN` |
| Wi-Fi гасится при APN+роуминге | производный `wifi` в `ServerConfigMapper` | unit-тест маппера + прогон | при трёх условиях `wifi=false`, иначе — как задано |
| Обратимость обоих флагов | `"0"` при выключенном флаге; Wi-Fi из конфигурации | прогон | после снятия флагов состояние возвращается |
| APN в QR не читается камерой | AES-GCM `enc:v1:` + клиентская расшифровка | тесты обеих сторон | значение не содержит пароль открытым текстом; клиент применяет APN |
| Совместимость | открытый JSON читается по-прежнему | тесты | старый формат не ломается |

---

## 6. Дефект 2026-12-22: Wi-Fi не гасился при bootstrap (ИСПРАВЛЕНО)

Итерация 7 настоящего плана описала правило «Wi-Fi гасится, **только если APN реально записан**», но в
коде `ApnBootstrapManager.apply()` условие было ужесточено до `roamingRequested && apnApplied` (флаг
роуминга в QR). Это была **ошибка условия**, но прогон на живом устройстве (SM-A315F, Android 10)
показал, что главная причина иная: платформа **запрещает** приложению переключать Wi-Fi —
`I/WifiService: setWifiEnabled not allowed for uid=…`, `setWifiEnabled` возвращает `false` и ничего не
делает при `targetSdk ≥ 29`; исключение для Device Owner есть только в новых версиях Android.

**Исправление (клиент):**
1. условие приведено к спецификации — Wi-Fi гасится при `apnApplied` (роуминг не нужен);
2. факт гашения **проверяется чтением** (иначе логировалось ложное «Wi-Fi disabled»);
3. резерв для Android 10: DO-«lockdown» Wi-Fi-конфигураций + отключение настроенных сетей —
   устройство уходит на мобильный канал (радио остаётся включённым; это ограничение платформы);
4. восстановлены места вызова bootstrap из `plan-qr-apn.md` §3.2
   (`AdminReceiver.onProfileProvisioningComplete`, `MainActivity.startServices`).

Полный разбор, доказательства с устройства и границы по версиям — `plan-qr-apn.md` §10.

> **Правило для парка:** клиентское управление Wi-Fi (`config.wifi` в `StatusControlService`) использует
> тот же `WifiManager.setWifiEnabled` — значит **на Android 10 (targetSdk ≥ 29) оно так же не работает**
> (ограничение платформы, а не конфигурации).
