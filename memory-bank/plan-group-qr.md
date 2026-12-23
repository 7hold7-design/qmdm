# План реализации: конструктор QR-кода развёртывания для групп устройств

> **Статус:** ✅ **РЕАЛИЗОВАНО И ВЫКАЧЕНО (2026-12-20/21).** Миграций БД **нет** (схема не меняется).
> **Итерация 2 (2026-12-21):** страница переименована в «Генератор QR-кода», добавлены поля
> `downloadLocation`, `signatureChecksum` (с подсчётом по предзагруженному APK), `extraBundle`;
> маршрут панели — `POST /api/groups/{id}/qr-payload`; подсчёт проверяемой подписи APK —
> `POST /api/qr/apk-signature` (файл не сохраняется). См. §8.
> **Тип:** внутренний Tech Spec (скилл `tech-spec-writer`, режим **В**).
> **Область:** backend (новый маршрут `GET /api/groups/{id}/qr-payload`, вынос общего
> построителя payload в `QrProvisioningService`), панель (новая страница `/admin/qr` в разделе
> «Администрирование»). Android-клиент **не меняется** — используется уже поддержанный им
> контракт QR-ключей (`Const.QR_*_ATTR`, `AdminReceiver`).
> **Связанные документы:** `.clinerules/03-api-contracts.md` (§3, §4.5, §7 Contract Guard),
> `.clinerules/02-server-backend.md` (§1 слои, §6a.1 DTO, §7 чек-лист),
> `.clinerules/06-frontend-modern-web.md` (§2 Modern Web Guidance, §4 типизация, §6c стиль страниц),
> `.clinerules/04-security-mdm.md` (§2 недоверенные данные, §7 аудит).

---

## 1. Задача

Дать администратору **конструктор** QR-кода развёртывания **для группы устройств**: выбрать
узел дерева (компанию/проект), при необходимости — конфигурацию, и получить готовый
provisioning-QR, при сканировании которого «чистое» устройство разворачивается **сразу в эту
группу**. Разместить в разделе **«Администрирование»** панели.

---

## 2. Контекст «as-is» (проверено по коду)

| Слой | Файл | Что есть |
|---|---|---|
| Backend | `controller/DeviceQrController` | `GET /api/devices/{deviceId}/qr-payload` — provisioning-payload для **конкретного** устройства (`DEVICE_ID` в `PROVISIONING_ADMIN_EXTRAS_BUNDLE`) |
| Backend | `dto/hmdm/DeviceEnrollOptions` | поля `customer`, `configuration`, `groups` (путь `My Company/Sales Devices`) |
| Backend | `service/DeviceService.getHmdmConfigForDevice` | применяет группу (`options.groups`) и конфигурацию **только если ещё не заданы**; авто-создания устройства **нет** (неизвестное — `403`) |
| Backend | `service/group/GroupTreePolicy.resolveByPath` | разбор пути группы из enrollment (`/`-разделитель, регистронезависимо) |
| Backend | `model/Configuration.qrcodekey` | поле «Другие записи QR-кода» — **в построении QR не используется** (мёртвое), не трогаем |
| Android | `AdminReceiver.updateSettings` | читает `kz.qurity.mdm.GROUP` → `setCreateOptionGroup`, `kz.qurity.mdm.CONFIG` → `setCreateOptionConfigName`, `kz.qurity.mdm.DEVICE_ID` (опц.) |
| Android | `task/GetServerConfigTask` | отправляет `DeviceCreateOptions` **только при первом старте** (конфигурации ещё нет) |
| Панель | `pages/admin/Groups.tsx` | дерево групп; действия узла |
| Панель | `components/QrCodeModal.tsx` | рендер QR устройства (`qrcode.react`, `QRCodeSVG`, печать) |

**Стенд:** `RF8N90KMN9J` (Samsung SM-A315F, Android 12 / API 31, Device Owner), в контуре — `test3`.

---

## 3. Решения

### 3.1. Групповой QR — без `DEVICE_ID` (многоразовый)

Устройство при enrollment сообщает **свой** идентификатор (serial/IMEI), а устройство уже
должно существовать в БД (импорт). Групповой QR несёт **путь группы** и (опц.) имя
конфигурации — поэтому один код годится для любого числа заранее импортированных устройств.

### 3.2. Значение `GROUP` — путь от корня через `/`

Клиент читает `kz.qurity.mdm.GROUP` строкой и **делит по запятой**
(`DeviceCreateOptions.setGroups(String)`), поэтому в QR кладём **один** путь
(`My Company/Sales Devices`). Совпадает с `GroupTreePolicy.resolveByPath`.

### 3.3. Конфигурация — опциональное переопределение

Приоритет: **явный выбор в конструкторе → конфигурация по умолчанию у узла → (если ничего)
исторический дефолт сервера**. Резолв и запись `CONFIG` — на сервере; панель передаёт
`configurationId` опциональным query-параметром.

### 3.4. Общий построитель payload — `QrProvisioningService`

Логика сборки payload уже есть в `DeviceQrController`. Дублировать её для групп нельзя
(DRY/SOLID) → выносим в `service/provisioning/QrProvisioningService` (`@Service`).
`DeviceQrController` становится тонким. Поведение device-QR **не меняется** (те же ключи, тот же
`409` при отсутствии APK).

---

## 4. Контракт

| Элемент | Где | Значение |
|---|---|---|
| Маршрут | `GroupController` | `GET /api/groups/{id}/qr-payload` (`?configurationId=` — опц.), `@PreAuthorize("hasAuthority('device:read')")` |
| DTO ответа | `dto/QrPayloadDto` | `payload` (JSON-строка), `target` (`GROUP`), `groupId`, `groupName`, `groupPath`, `configurationId`, `configurationName`, `serverUrl` |
| Построитель | `service/provisioning/QrProvisioningService` | `buildDevicePayload(deviceId, config)`, `buildGroupPayload(groupPath, configurationName, config)`, `getServerUrl()` |
| Снимок формы API | `backend/api/api-surface.txt` | +1 строка — **дифф только добавление** |
| Коды ошибок | — | `404` — группы нет; `409` — APK DPC не найден; `400` — указана несуществующая `configurationId` |

**Ключи QR (`PROVISIONING_ADMIN_EXTRAS_BUNDLE`)** для группы: `kz.qurity.mdm.GROUP` (путь),
`kz.qurity.mdm.CONFIG` (имя конфигурации, если резолвится), `kz.qurity.mdm.BASE_URL`,
`kz.qurity.mdm.SECONDARY_BASE_URL`, `kz.qurity.mdm.SERVER_PROJECT` (`""`), `mdmServerUrl`
(совместимость). `DEVICE_ID` **отсутствует**.

---

## 5. Панель

| Артефакт | Роль |
|---|---|
| `pages/admin/GroupQr.tsx` | страница-конструктор: выбор группы (дерево), опц. конфигурация, QR (`QRCodeSVG`), сводка, печать |
| `api/groups.ts` → `useGroupQrPayload` | хук запроса payload |
| `types/index.ts` → `GroupQrPayload` | TS-зеркало `QrPayloadDto` (поле-в-поле) |
| `layouts/MainLayout.tsx` | пункт «QR-коды групп» в подменю «Администрирование» (иконка `QrCode`) |
| `App.tsx` | ленивый маршрут `/admin/qr` |
| `pages/admin/Groups.tsx` | кнопка узла «QR-код развёртывания» → `/admin/qr?groupId=<id>` |

Права: страница доступна всем ролям (как дерево групп и device-QR) — данные не секретны
(адрес сервера, путь группы, URL APK), а запись/удаление к ней не привязаны.

---

## 6. Проверки

- backend: `compileJava`, `test` (`QrProvisioningServiceTest`, обновлённый `DeviceQrControllerTest`),
  `updateApiSnapshot` (дифф — добавление).
- панель: `typecheck:all`, `lint`, `build`.
- ручной прогон: открыть `/admin/qr`, выбрать группу → QR отрисован, печать работает.

---

## 7. Матрица трассируемости

| Требование | Реализация | Проверка | Критерий |
|---|---|---|---|
| QR для группы несёт путь группы | `QrProvisioningService.buildGroupPayload` | `QrProvisioningServiceTest` | в bundle есть `kz.qurity.mdm.GROUP` = путь, нет `DEVICE_ID` |
| Переопределение конфигурации | `GroupController.qrPayload` (+ опц. `configurationId`) | тест/ручной | `CONFIG` = имя выбранной конфигурации |
| Отсутствие APK DPC → явная ошибка | `QrProvisioningService` | тест | `409` |
| Панель в разделе «Администрирование» | `MainLayout` → `/admin/qr` | ручной | пункт виден, страница открывается |
| Контракт не сломан | `api-surface.txt` | `ApiSurfaceSnapshotTest` | дифф — только добавление |

---

## 8. Итерация 2 — «Генератор QR-кода»: поля и подсчёт подписи (2026-12-21)

**Запрос владельца:** «QR-код для группы» переименовать в «Генератор QR-кода»; добавить поля
`download location`, `admin signature checksum`, возможность подсчёта checksum APK (предзагрузка
для подсчёта), `extra bundle`.

### 8.1. Что добавлено

| Элемент | Где | Значение |
|---|---|---|
| Маршрут (полный вариант) | `GroupController` | `POST /api/groups/{id}/qr-payload` (`device:read`), тело `QrPayloadRequest`; GET сохранён (совместимость) |
| DTO запроса | `dto/QrPayloadRequest` | `configurationId`, `downloadLocation` (http(s), ≤2048), `signatureChecksum` (base64url, ≤128), `extraBundle` (≤50 записей) — все опц. |
| DTO ответа | `dto/QrPayloadDto` | + `downloadLocation`, `signatureChecksum` (фактические значения, показываются в панели) |
| Построитель | `QrProvisioningService` | `buildGroupQr(...)` + `BuiltPayload`; приоритет: запрос → настройки сервера → БД |
| Подсчёт подписи | `QrController` (`/api/qr`) | `POST /api/qr/apk-signature` (multipart, файл **не** сохраняется; `ApkInspectionService`/`ApkSignatureService`) |
| DTO ответа подписи | `dto/ApkSignatureDto` | `signatureChecksum`, `packageName`, `appName`, `versionName`, `sizeBytes`, `bundle` |
| Панель | `pages/admin/GroupQr.tsx` | заголовок «Генератор QR-кода», поля download location / checksum / extra bundle, кнопка «Посчитать из APK», кнопка «Сформировать» |
| Хуки панели | `api/groups.ts` (`useBuildGroupQr`), `api/qr.ts` (`useComputeApkSignature`) | POST-мутации (запрос по кнопке, чтобы не спамить при вводе) |
| Пункт меню | `layouts/MainLayout.tsx` | «Генератор QR-кода» в «Администрировании» |

### 8.2. Правила безопасности (обязательно к соблюдению)

1. **`downloadLocation` — только `http(s)`** (`@Pattern`): иначе мастер настройки не скачает APK.
2. **`signatureChecksum` — только base64url-символы** (`@Pattern`) — недоверенный ввод.
3. **Зарезервированные ключи `extraBundle` игнорируются** (`BASE_URL`, `SECONDARY_BASE_URL`,
   `SERVER_PROJECT`, `DEVICE_ID`, `GROUP`, `CONFIG`, `mdmServerUrl`): свободный ввод не должен
   молча подменять адрес сервера/группу/идентификатор — иначе устройство уедет не туда.
4. **Файл при подсчёте подписи не сохраняется** (временный файл удаляется), размер ограничен
   `apk-checksum-max-bytes` (500 МиБ); права — `device:read` (операция ничего не меняет).
5. Секретов в контракте нет; в логи — только размер/признак контейнера.

### 8.3. Проверки итерации 2

- backend: `compileJava`/`compileTestJava` ✅, `updateApiSnapshot` + `test` — **BUILD SUCCESSFUL**
  (`QrProvisioningServiceTest` +5: ручной download location без APK в каталоге, ручной checksum,
  слияние `extraBundle`, игнор зарезервированных ключей, `BuiltPayload`);
  снимок API — дифф **только добавление** (+2 строки: `POST /api/groups/{id}/qr-payload`,
  `POST /api/qr/apk-signature`).
- панель: `typecheck:all`/`lint`/`build` — 0 ошибок; чанк `GroupQr-*.js` в сборке.
- выкатка — см. `activeContext.md` / `progress.md`.

---

## 9. Итерация 3 — Wi-Fi и поиск в списках (2026-12-21)

**Запрос владельца:** добавить «WiFi SSID», «WiFi пароль», «Тип защиты WiFi»; в полях
«Группа (компания / проект)» и «Конфигурация (необязательно)» — возможность поиска при вводе.

### 9.1. Wi-Fi развёртывания

| Элемент | Решение |
|---|---|
| API | `QrPayloadRequest` + `wifiSsid` (≤64), `wifiPassword` (≤256), `wifiSecurity` (`@Pattern` `WPA|WPA2|WPA3|SAE|WEP|EAP|NONE`, регистр не важен) |
| Приоритет | ручной Wi-Fi генератора → Wi-Fi конфигурации → нет Wi-Fi. Реализовано в `QrProvisioningService.putWifi(...)` |
| Значения типа | приводятся к словарю Android (`normalizeWifiSecurity`): `WPA/WPA2/WPA3/SAE → WPA`, `WEP`, `EAP`, прочее/пусто → `NONE` |
| `NONE` | пароль **не передаётся** (открытая сеть; пустой пароль мастер считает ошибкой). В UI поле пароля **блокируется** с пояснением — чтобы «пароль пропал» не было тихой неожиданностью |
| Отчётность | `BuiltPayload`/`QrPayloadDto` отдают фактические `wifiSsid`/`wifiSecurity`; **пароль не возвращается** и не показывается в сводке |
| Секреты | `wifiPassword` — учётные данные: не логируется, в аудит не пишется (§1.2 `04-security-mdm.md`); поля ввода — `type="password"` с явным «показать» |

### 9.2. Поиск в списках (группа, конфигурация)

**Решение — нативный `<input list>` + `<datalist>`** (компонент `components/ui/SearchSelect.tsx`).
Основание: гайд **`forms`** (Modern Web Guidance), матрица выбора контрола — для **«10+ / динамических»**
одиночных списков рекомендован именно `<input list>` («Fuzzy Search: prevents scrolling fatigue in
massive sets»). Самописный combobox (`role="listbox"`) не используется: фильтрацию, клавиатуру,
мобильное поведение и доступность делает браузер (правило 06 §3 — нативные стандарты вместо JS-костылей).

**Ключевые правила компонента (обязательны к соблюдению):**

1. **Значение = id, отображается подпись.** Пользователь выбирает **подпись**, компонент сопоставляет
   её с опцией и отдаёт наружу **`value` (id)**. Свободный текст — не выбор.
2. **Подписи обязаны быть уникальными.** У групп подпись — **полный путь** (`groupPathLabel`, уникален
   по построению: имя уникально в пределах родителя). У конфигураций имена **могут повторяться**,
   поэтому `disambiguate()` добавляет к совпадающим подписям короткий id — иначе выбор был бы
   неоднозначным (молчаливая подмена конфигурации).
3. **Возврат к прежнему выбору на `blur`**, если текст не совпал ни с одной подписью; полная очистка
   поля = «не выбрано» (у конфигурации это документированный смысл «по умолчанию у группы»).
4. **Атрибуты ввода** по гайду `forms` §3: `autoComplete="off"`, `autoCorrect="off"`,
   `autoCapitalize="none"`, `spellCheck={false}` — поля содержат идентификаторы/поиск, не прозу.
5. **Видимый `<label for>`** сохраняется (WCAG 3.3.2 — Labels or Instructions).

**Что НЕ применимо (проверено и отклонено):**

- `appearance: base-select` (гайд `rich-media-picker`, «Customizable Select») — **Limited availability**
  (Chrome 135 / Edge 135 / Safari 27, **Firefox не поддерживает**) и, главное, **не даёт фильтрации
  при вводе**, то есть задачу не решает. Не применяем.
- Радиокнопки для типа защиты Wi-Fi (матрица: «2–5 → radio») — в компактной сетке формы 4 радиокнопки
  раздували бы раскладку; матрица допускает `<select>`, «когда место ограничено» (`space is constrained`).
  Использован нативный `<select>` (исключение осознанное).

### 9.3. Проверки итерации 3

- backend: `compileJava`/`test` — **BUILD SUCCESSFUL** (`QrProvisioningServiceTest` **14**: +4 теста Wi-Fi —
  приоритет ручного Wi-Fi, Wi-Fi из конфигурации, открытая сеть (пароль не уходит), фактические
  значения в `BuiltPayload`). Снимок API **не менялся** (форма маршрутов та же — добавлены поля DTO).
- панель: `typecheck:all`/`lint`/`build` — 0 ошибок; новый чанк `GroupQr-*.js`.
- выкатка — см. `activeContext.md` / `progress.md`.

---

## 10. Итерация 4 — «спрашивает ID» и видимость extra bundle (2026-12-21, дефект на боевом контуре)

**Жалоба владельца:** при генерации для «My Company» телефон при развёртывании **не принимается —
спрашивает id**; extra bundle **не добавляется** в QR.

### 10.1. Дефект «спрашивает id» — групповой QR не нёс `DEVICE_ID_USE`

**Разбор (по коду клиента).** Сборка клиента идёт с `DEVICE_ID_CHOICE = "user"`
(`qurity-mdm-android/app/build.gradle`) — «идентификатор выбирает человек». Тогда
`ui/MdmChoiceSetupActivity.onCreate`:

```java
if (settingsHelper.getDeviceId() == null || length == 0) {
    String deviceIdUse = settingsHelper.getDeviceIdUse();          // ← из QR: kz.qurity.mdm.DEVICE_ID_USE
    if ("imei".equals(deviceIdUse))        deviceId = intent.getStringExtra(EXTRA_PROVISIONING_IMEI);
    else if ("serial".equals(deviceIdUse)) deviceId = intent.getStringExtra(EXTRA_PROVISIONING_SERIAL_NUMBER);
    else { displayEnterDeviceIdDialog(); return; }                 // ← ДИАЛОГ «введите id»
    …
```

`DEVICE_ID_USE` заполняется **только** из QR (`AdminReceiver.updateSettings`, читается **лишь когда
`DEVICE_ID` не задан** — то есть ровно в случае группового кода). Генератор его не клал, поэтому
мастер настройки спрашивал id у человека. Резервный путь (`MainActivity.startLauncher` →
`SystemUtils.autoSetDeviceId`) тоже опирается на `getDeviceIdUse()` — без ключа он не срабатывает.

**Исправление.** Групповой QR **всегда** несёт `kz.qurity.mdm.DEVICE_ID_USE`: `serial` по умолчанию
(серийный номер стабильнее IMEI, а IMEI-привязка мешает замене устройства), `imei` — выбор в панели.
Реализация: `QrPayloadRequest.deviceIdUse` (панель) → `QrProvisioningService.normalizeDeviceIdUse`
(пусто/неизвестно → `serial`, с WARN) → extras. Ключ **добавлен в зарезервированные**: свободный ввод
extra bundle его не подменяет. QR **конкретного** устройства ключ не несёт — там ID задан явно.

### 10.2. Дефект «extra bundle не добавляется» — отброс был невидимым

**Разбор.** Механика была исправна (merge в `PROVISIONING_ADMIN_EXTRAS_BUNDLE` покрыт тестом), но:
- если админ вписывал **зарезервированный** ключ (типичный случай: `kz.qurity.mdm.DEVICE_ID`, чтобы
  телефон не спрашивал id) — запись отбрасывалась **молча** (только WARN в логах backend);
- в панели extra bundle **вообще не отображался** в сводке результата — проверить «попало ли» было
  нечем, а предупреждение о зарезервированных ключах показывалось только при пустом списке строк.

**Исправление.** Сервер возвращает `extraKeys` (что попало) и `ignoredExtraKeys` (что отброшено);
панель показывает **обе** строки в сводке, а при отброшенных — предупреждение с их перечислением и
объяснением, что этими ключами управляют поля формы. Пояснение про зарезервированные ключи теперь
видно **постоянно**, а не только при пустом списке записей.

**Правило на будущее (QR-контур):** любое «молча отброшенное» значение из панели обязано
возвращаться в ответе и показываться в UI — тихий `WARN` в логах backend администратору не виден.

### 10.3. Проверки итерации 4

- backend: `test --tests QrProvisioningServiceTest` — **BUILD SUCCESSFUL**, тестов стало **19**
  (+5: `DEVICE_ID_USE` по умолчанию, `imei` из панели, отсутствие ключа в QR устройства,
  зарезервированный `DEVICE_ID_USE`, отчёт `extraKeys`/`ignoredExtraKeys`).
- снимок API **не менялся** (форма маршрутов та же — добавлены поля DTO).
- панель: `typecheck:all`/`lint`/`build` — см. `activeContext.md`.
- выкатка — см. `activeContext.md` / `progress.md`.

---

## 11. Итерация 5 — «телефон не принимается»: 400 на enrollment (2026-12-21, боевой контур)

**Жалоба владельца:** после фикса ID по серийному номеру устройство всё равно не разворачивается;
при попытке настроить APN сервер отвечает **`http status 400` для `RF8NA0A7SPB`** (группа «My Company»).

### 11.1. Диагноз — по логам контура, а не по догадкам

В `docker logs qmdm-backend` найдено (17:16:30):

```
Unhandled exception in request handling:
org.springframework.http.converter.HttpMessageNotReadableException:
  JSON parse error: Cannot deserialize value of type `java.lang.String` from Array value (token `JsonToken.START_ARRAY`)
...
through reference chain: com.qmdm.dto.hmdm.DeviceEnrollOptions["groups"]
```

Это **не** сохранение APN и не панель: падает **enrollment**
(`POST /rest/public/sync/configuration/{number}`). Ошибка `HttpMessageNotReadableException`
наследует `RuntimeException`, поэтому `GlobalExceptionHandler.handleRuntimeException` отдаёт **400**
(и панель показывает длинный текст разбора JSON).

### 11.2. Причина

| Сторона | Факт |
|---|---|
| Клиент | `json/DeviceCreateOptions` — поле `List<String> groups`; на первом старте `GetServerConfigTask` кладёт туда **Set** (`getCreateOptionGroup()`), значит в теле запроса уходит **JSON-массив**: `{"groups":["My Company"]}` |
| Сервер (было) | у `DeviceEnrollOptions.groups` **три** сеттера (`String[]`, `Set<String>`, `String`) + lombok-поле `List`; Jackson выбирал **строковый** → массив отвергался |
| Следствие | 400 → устройство не получает конфигурацию; вместе с ней не приезжает и **APN** (`ApnPolicyManager` применяет APN только после успешной синхронизации) — поэтому «APN не прописывается» |

Дефект проявился именно с **групповым QR**: до него опции enrollment не заполнялись, и `groups`
в запрос не попадало.

### 11.3. Исправление (серверное, APK не требуется)

`DeviceEnrollOptions.groups` разбирается явным **десериализатором**
(`DeviceEnrollOptions.GroupPathListDeserializer`): принимаются **обе** формы — JSON-массив (наши
сборки) и CSV-строка (историческая форма HMDM), элемент массива тоже может быть CSV; пустые
элементы отбрасываются, «ничего» → `null`. Неоднозначность «какой сеттер выберет Jackson» устранена.

**Почему сервер, а не клиент:** устройство в поле уже слало массив; контур устройств обязан
принимать эту форму (совместимость `/rest/**`, `03-api-contracts.md` §1.2). Правка клиента
(CSV-строка) — отдельный шаг с прогоном на устройстве, для исправления здесь не нужна.

### 11.4. Проверки

- `DeviceEnrollOptionsJsonTest` (**8**): массив (точный боевой кейс), путь со слэшем, несколько
  групп, CSV-строка, CSV внутри массива, пустые элементы → `null`, отсутствие/`null`, неизвестные поля.
- боевая проверка после выкатки: `POST /rest/public/sync/configuration/TEST-NOT-REGISTERED` с телом
  `{"groups":["My Company"]}` → **`403`** (запрос разобран, устройство неизвестно) вместо прежнего
  `400`; в логах — 0 `Cannot deserialize value of type`.
- регрессия по QR: `QrProvisioningServiceTest` **19** — без изменений.

### 11.5. Про APN (ответ на вопрос «как сделать, чтобы APN прописывался»)

Механизм уже есть (V39): APN из **конфигурации** применяется клиентом как **override APN**
(`DevicePolicyManager.addOverrideApn` + `setOverrideApnsEnabled`), требует **Device Owner** и
**Android 9+ (API 28)**; вызов — в `ConfigUpdater.updatePolicies()`, то есть **после успешной
синхронизации конфигурации**. В логе устройства это видно как
`APN applied: added=N, …` / `APN: override APNs enabled`, а признак «записи не нужны» —
`APN: already up to date`.

Значит порядок такой: (1) в конфигурации группы включить тумблер **«Применять APN из этой
конфигурации»** и заполнить точку доступа (имя + APN — обязательны); (2) устройство должно
**дойти до сервера** и получить конфигурацию — для этого в QR есть Wi-Fi (или сеть оператора);
(3) после синхронизации APN применяется и включается override.

**Ограничение (обсуждаемо):** если мобильные данные нужны **до** первой синхронизации (закрытая
APN, интернета нет вовсе) — конфигурация приехать не может, и APN замкнут сам на себя.
Вариант решения — передавать APN **в QR** (provisioning-extras) и применять его клиентом сразу,
до сети; это отдельная фича (клиент + генератор QR + контракт) и требует спецификации
(`tech-spec-writer`) перед реализацией.
