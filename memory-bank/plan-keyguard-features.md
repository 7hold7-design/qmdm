# Спецификация: ограничения экрана блокировки — `keyguardDisabledFeatures` (бэклог §11.3)

**Версия:** 1.0 (2026-12-20) · **Тип:** внутренний Tech Spec (режим В скилла `tech-spec-writer`)
**Источник:** бэклог §11.3 `memory-bank/plan-samsung-debloat.md` — «`setKeyguardDisabledFeatures`
(экран блокировки One UI: отпечаток/камера/уведомления/виджеты) — закрывает локскрин для киоска».
**Статус:** ✅ **реализовано, выкачено и проверено на устройстве `RF8N90KMN9J` (2026-12-20).**
маска политики подтверждена платформой (`disabledKeyguardFeatures=6` → `0` при снятии), два дефекта,
найденные прогоном (объявление `uses-policy` и кэш политик в записи админа ⇒ однократная
перезагрузка), исправлены и задокументированы. Поведенческая проверка на локскрине **не выполнена**:
на стенде нет экранного замка (нужен аппарат с PIN/ключом либо проверка владельцем). Результаты —
`memory-bank/progress.md` (раздел «Ограничения экрана блокировки») и бэклог §11.3
`plan-samsung-debloat.md`.

---

## 1. Задача и требования

**Проблема.** У киоска есть собственный `LockActivity`, но **системный** экран блокировки остаётся
доступным (кнопка питания) и на нём живут функции, которые киоск не контролирует: камера, содержимое
уведомлений, виджеты, Smart Lock, биометрия. Device Owner может их выключить одним API —
`DevicePolicyManager.setKeyguardDisabledFeatures(admin, mask)`.

**Требования (проверяемые):**

| # | Требование | Критерий проверки |
|---|---|---|
| K1 | Набор — **каталог серверных имён** (как `restrictions`), а не произвольный CSV масок | неизвестное имя отбрасывается (`WARN` без значения), панель строится из каталога (источник истины — сервер) |
| K2 | Значения масок и уровни `minApi` — **из первоисточников**, не «по памяти» | `javap -constants` по `android.jar` + `platforms/android-36/data/api-versions.xml`; тест-страж сверяет каталог с этими значениями |
| K3 | По умолчанию — **пусто** (`NULL`) = «не вмешиваться»; поведение существующих конфигураций и старых APK не меняется | `NULL` ⇒ маска `0`; клиент без поля ничего не делает |
| K4 | Применение под Device Owner, **идемпотентно**, с **обратимостью**: пустой набор ⇒ маска `0` (`KEYGUARD_DISABLE_FEATURES_NONE`) | снятие всех пунктов возвращает локскрин в исходное состояние |
| K5 | Фичи, недоступные на текущем API, **не отправляются** платформе | клиент строит маску только из записей с `minApi ≤ Build.VERSION.SDK_INT` — иначе на старом устройстве был бы ложный `WARN` |
| K6 | Deprecated-флаги не используются | `KEYGUARD_DISABLE_REMOTE_INPUT` (deprecated с API 33) **исключён из каталога** — фиксируется тестом |
| K7 | Факт применения проверяется чтением (`getKeyguardDisabledFeatures`) → расхождение `WARN` | «принято и не сохранено» не остаётся незамеченным |
| K8 | Проверка на устройстве — **поведенческая** (реальный локскрин), а не только по маске | скриншот экрана блокировки до/после (камера исчезает) + `dumpsys device_policy` |

## 2. Каталог (значения и уровни — из платформы, проверено 2026-12-20)

`javap -constants -cp android-36/android.jar android.app.admin.DevicePolicyManager`;
`since` — `platforms/android-36/data/api-versions.xml`.

| Имя в каталоге | Маска | minApi | Что делает (подпись в панели) |
|---|---|---|---|
| `widgets_all` | `1` | 17 | Запретить виджеты на экране блокировки |
| `secure_camera` | `2` | 17 | Запретить камеру на экране блокировки |
| `secure_notifications` | `4` | 21 | Запретить уведомления на экране блокировки |
| `unredacted_notifications` | `8` | 21 | Скрывать содержимое уведомлений (показывать без текста) |
| `trust_agents` | `16` | 21 | Запретить Smart Lock (доверенные агенты) |
| `fingerprint` | `32` | 21 | Запретить разблокировку по отпечатку |
| `face` | `128` | 28 | Запретить разблокировку по лицу |
| `iris` | `256` | 28 | Запретить разблокировку по радужке |
| `biometrics` | `416` (= `32|128|256`) | 28 | Запретить биометрию целиком |
| `shortcuts_all` | `512` | 34 | Запретить сочетания клавиш на экране блокировки |

**Сознательно НЕ включены** (фиксируется тестом-стражем):

- `KEYGUARD_DISABLE_REMOTE_INPUT` (`64`) — **deprecated с API 33**: обещать эффект нельзя (правило K6);
- `KEYGUARD_DISABLE_FEATURES_ALL` (`2147483647`) — «всё сразу»: вайлдкард, включая неизвестные нам
  функции; администратор должен видеть, что именно выключает (и на One UI часть битов не действует);
- `KEYGUARD_DISABLE_FEATURES_NONE` (`0`) — это не «фича», а «снять всё»: выражается **пустым набором** (K4).

## 3. Данные (Flyway)

**Следующий свободный номер — V60.** Файл
`backend/src/main/resources/db/migration/V60__configuration_keyguard_features.sql`:

```sql
ALTER TABLE configurations
    ADD COLUMN IF NOT EXISTS keyguard_disabled_features VARCHAR(512);

COMMENT ON COLUMN configurations.keyguard_disabled_features IS
    'CSV имён ограничений экрана блокировки (каталог KeyguardFeatureCatalog). NULL = не вмешиваться';
```

Правила те же, что у V59/V57: колонка **nullable**, тип задан явно, имя колонки — явным
`@Column(name = …, length = 512)` (сверка типа в `ddl-auto: validate`), миграция аддитивная.

## 4. Синхронизация типов

| Слой | Имя | Тип |
|---|---|---|
| DDL | `configurations.keyguard_disabled_features` | `character varying(512)`, nullable |
| JPA | `Configuration.keyguardDisabledFeatures` | `String`, `@Column(name = "keyguard_disabled_features", length = 512)` |
| DTO запрос/ответ | `ConfigurationRequest/Response.keyguardDisabledFeatures` | `String` |
| mapper → hmdm | `ServerConfigMapper` (обычный маппинг строки, как `restrictions`) | — |
| контур устройства | `dto/hmdm/ServerConfig.keyguardDisabledFeatures` | `String` |
| TS | `Configuration.keyguardDisabledFeatures?: string` | — |
| Android | `json/ServerConfig.keyguardDisabledFeatures` + getter/setter | `String` |

## 5. Backend — правки по файлам

| # | Файл | Правка |
|---|---|---|
| 1 | `resources/db/migration/V60__configuration_keyguard_features.sql` | **новый** (см. §3) |
| 2 | `service/security/KeyguardFeatureCatalog.java` | **новый** каталог: `record Feature(String name, String label, int mask, int minApi)`, `List<Feature> features()`, `Set<String> names()`, `int maskFor(Collection<String> names, int apiLevel)`, `String canonicalize(String csv)` (обрезка, дедупликация по порядку каталога, неизвестные имена отбрасываются с `log.warn` **без значения**), `String labelsHint()` |
| 3 | `model/Configuration.java` | `@Column(name = "keyguard_disabled_features", length = 512) private String keyguardDisabledFeatures;` |
| 4 | `dto/ConfigurationRequest.java`, `dto/ConfigurationResponse.java`, `dto/hmdm/ServerConfig.java` | `private String keyguardDisabledFeatures;` |
| 5 | `service/ConfigurationService.java` | `config.setKeyguardDisabledFeatures(KeyguardFeatureCatalog.canonicalize(request.getKeyguardDisabledFeatures()));` (рядом с `sanitizeRestrictions`) |
| 6 | `service/profile/ProfileFieldRegistry.java` | поле-строка `keyguardDisabledFeatures` в `SECTION_KIOSK` с подсказкой (не опасное — как `restrictions`? **проверить при реализации**; если `restrictions` помечен опасным — пометить так же, иначе не опасным) |
| 7 | `test/.../service/security/KeyguardFeatureCatalogTest.java` | **новый**: (a) значения масок совпадают с `DevicePolicyManager.KEYGUARD_DISABLE_*` (рефлексией по `android.jar` — недоступен в тестах ⇒ сверка с **жёстко зафиксированным** набором из §2 + комментарий-источник); (b) `remote_input`/`features_all`/`features_none` отсутствуют (K6); (c) `canonicalize` дедуплицирует и отбрасывает мусор; (d) `maskFor` фильтрует по `minApi` (K5) и бинарно совпадает с суммой масок |
| 8 | `test/.../model/ConfigurationKeyguardFeaturesSchemaTest.java` | **новый** страж-тест миграции V60 (по образцу V57/V59) |

## 6. Панель (React/TS)

| Файл | Правка |
|---|---|
| `types/index.ts` | `keyguardDisabledFeatures?: string;` |
| `components/configuration/KeyguardFeatureSelector.tsx` | **новый** компонент-зеркало каталога (как `RestrictionSelector.tsx`): чекбоксы с подписями и уровнями «Android N+», группа «Экран блокировки», предупреждение о One UI (часть битов вендор может не поддержать — проверять на устройстве) |
| `pages/ConfigurationForm.tsx` | состояние/загрузка + `KeyguardFeatureSelector` в карточке **«Режим киоска»** (рядом с `kioskKeyguard`), передача значения в payload (уже через `...formData`) |

Требования `06-frontend-modern-web.md`: перед UI — `search`/`retrieve` (`checkbox group`/`fieldset`);
`any` запрещён; серые `dark:*` не добавлять; `<fieldset>`/`<legend>` — как в `RestrictionSelector`.

## 7. Android-клиент

| Файл | Правка |
|---|---|
| `util/KeyguardFeaturePolicy.java` | **новый**, чистый (JVM-тесты): каталог `name → mask/minApi` (зеркало сервера), `maskFor(csv, apiLevel)` (неизвестные имена игнорируются, фильтр по `apiLevel`), `describe(mask)` для лога (имена, не числа) |
| `helper/SecurityPolicyManager.java` | новый шаг `applyKeyguardFeatures(dpm, admin, config)`: маска → `setKeyguardDisabledFeatures`, чтение `getKeyguardDisabledFeatures` → при расхождении `WARN`; вызывается из `applyAndReport(...)` (единая точка G9-политик, уже под DO-проверкой и под `ConfigUpdater.updatePolicies()`) |
| `json/ServerConfig.java` | поле `keyguardDisabledFeatures` + getter/setter (как `restrictions`) |
| `res/xml/device_admin.xml` | **`<disable-keyguard-features />`** в `<uses-policies>` — без него платформа отказывает `setKeyguardDisabledFeatures` («Admin … did not specify uses-policy for: disable-keyguard-features», **дефект найден прогоном 2026-12-20**). Общее правило: новая DO-политика ⇒ новый `uses-policy` в админ-XML |
| `device_admin.xml` + план выкатки | **Требуется ОДНА перезагрузка после первого APK с новой политикой**: список `uses-policy` кэшируется в записи активного админа, публичного API обновления нет (`setActiveAdmin` — `@hide` и требует `MANAGE_DEVICE_ADMINS`, т.е. только системные/подписанные приложения; проверено по AOSP API 31 и прогоном 2026-12-20: рефлексия падает, а после ребута политика применяется — `Keyguard disabled features applied: secure_camera,secure_notifications`, `disabledKeyguardFeatures=6`) |
| `test/.../util/KeyguardFeaturePolicyTest.java` | **новый**: пустой/`null` CSV ⇒ `0`; известные имена ⇒ сумма масок; `minApi` фильтрует (`shortcuts_all` при API 31 ⇒ 0); неизвестное имя игнорируется; `biometrics` = `fingerprint|face|iris` |
| R8 | новых DTO нет (поле в существующем `json/ServerConfig` — keep уже действует) |

## 8. Тесты и критерии прогона

| Слой | Критерий |
|---|---|
| Backend | `.\gradlew.bat test` (JDK 21) — 0 падений; новые `KeyguardFeatureCatalogTest` + `ConfigurationKeyguardFeaturesSchemaTest` |
| Панель | `typecheck:all`/`lint`/`build` — 0 ошибок |
| Клиент | `:app:testMasterReleaseUnitTest` (+`KeyguardFeaturePolicyTest`), `:app:lintMasterRelease`, `:app:assembleMasterRelease` — 0 |
| Устройство `RF8N90KMN9J` (факт 2026-12-20) | **1) Политика сохранена ✓:** `keyguardDisabledFeatures = "secure_camera,secure_notifications"` → после синхронизации `disabledKeyguardFeatures=6`, в логе `Keyguard disabled features applied: secure_camera,secure_notifications`, `WARN` «not applied» нет. **2) Найдены ДВА дефекта (исправлены):** (а) не был объявлен `uses-policy` `disable-keyguard-features` в `device_admin.xml` ⇒ платформа отказывала; (б) список политик **кэшируется** в записи админа ⇒ после обновления APK нужна однократная **перезагрузка** (публичного API обновления нет: `setActiveAdmin` требует `MANAGE_DEVICE_ADMINS`). После ребута политика применилась ✓. **3) Поведенческая проверка (скриншот локскрина) НЕ ВЫПОЛНЕНА:** на стенде нет экранного замка (keyguard = swipe/none) — иконок камеры/виджетов на локскрине не существует. Требуется устройство с PIN/графическим ключом ИЛИ проверка владельцем; код-путь подтверждён на уровне платформы (маска сохранена). **4) Обратимость:** очистка набора ⇒ `disabledKeyguardFeatures=0` |

## 9. Выкатка и откат

Backend → панель → APK → устройство; бэкап + теги `pre_keyguard_<stamp>`; миграция аддитивна
(откат кода не требует). Порядок обязателен: сначала backend (иначе панель сохранит поле, которого
нет в DTO — оно будет проигнорировано, а флаг потеряется без предупреждения).

## 10. Матрица трассируемости

| # | Требование | Реализация | Испытание | Критерий |
|---|---|---|---|---|
| K1 | Каталог на сервере | `KeyguardFeatureCatalog` | unit + прогон | неизвестное имя отброшено; панель = каталог |
| K2 | Значения из первоисточника | каталог с комментарием-источником | тест-страж | маски совпадают с §2 |
| K3 | По умолчанию пусто | nullable + `NULL` ⇒ `0` | прогон A/B | без политики локскрин не меняется |
| K4 | Обратимость | пустой набор ⇒ `0` | прогон (3) | иконка камеры вернулась |
| K5 | Фильтр по API | `maskFor(csv, apiLevel)` | unit + прогон | `shortcuts_all` на API 31 не отправляется |
| K6 | Deprecated исключены | каталог | тест-страж | `remote_input`/`features_all`/`none` отсутствуют |
| K7 | Проверка чтением | `getKeyguardDisabledFeatures` + `WARN` | прогон | 0 WARN при корректной маске |
| K8 | Поведенческая проверка | скриншот локскрина | прогон (2) | камеры нет после применения |

