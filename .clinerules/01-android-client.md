# 01 — Правила для Android-клиента

**Область применения:** `qurity-mdm-android/app/**`, `qurity-mdm-android/lib/**`,
любой код на Java, относящийся к MDM-клиенту.

---

## 1. Обязательные технологические требования

### 1.1. Фоновые задачи — WorkManager или BackgroundRunner

- **Отложенная/гарантированная** фоновая работа (сеть, синхронизация, сбор телеметрии,
  ретраи, очереди «отправь позже») — через **`androidx.work.Worker`**.
- **«Запрос → немедленное продолжение в UI»**, анонимный фон и **Direct Boot-команды**
  (locked-режим) — через **`kz.qurity.mdm.launcher.util.BackgroundRunner`**:
  `execute(Params...)` (doInBackground → onPostExecute в главном потоке) и
  `run(Runnable)` (fire-and-forget). Он заменяет `AsyncTask` 1:1 (single-thread executor +
  `Handler(getMainLooper())`) и, в отличие от WorkManager, доступен до разблокировки устройства.
- **ЗАПРЕЩЕНО** создавать новые `Service`, `IntentService`, `AlarmManager`-задачи,
  `AsyncTask` или «голые» `Thread` для фоновой работы.
  `AsyncTask` полностью выведен из проекта (Sprint 6, 2026-11-13) — новый код на нём писать нельзя.
- **Критерий выбора:** результат нужен «сейчас же» для продолжения логики/UI → `BackgroundRunner`;
  нужна гарантия выполнения после перезапуска/в фоне → `WorkManager`.
- Периодические задачи — `PeriodicWorkRequest`; разовые — `OneTimeWorkRequest`.
- Всегда использовать уникальные имена работ: `enqueueUniqueWork` /
  `enqueueUniquePeriodicWork` с явной политикой (`ExistingWorkPolicy.REPLACE` / `KEEP`) —
  чтобы не плодить дубли задач.
- Добавлять тег `Const.WORK_TAG_COMMON` — по нему задачи управляются как группа.
- Ограничения по сети/зарядке задавать явно, если задача того требует
  (`setConstraints(Constraints.Builder()...build())`).
- Ошибку сети обрабатывать **возвратом статуса**, а не падением:
  `Result.retry()` для временных сбоев, `Result.failure()` — когда ретрай бессмысленен.
  Эталон: `worker/RemoteLogWorker.java`.

### 1.2. Надёжное хранение команд и данных — локальная БД

- **Все команды и данные, которые должны пережить перезагрузку/обрыв сети,
  хранить в локальной БД**, а не в памяти.
- Хранилище: `SQLiteOpenHelper` (`db/DatabaseHelper.java`) + класс-таблица
  (шаблон `db/LogTable.java`, `db/LocationTable.java`).
- **Обязательный паттерн «очередь → отправка → удаление»:**
  1. Запись попадает в таблицу-очередь (`logs`, `locations`, `info_history`) со статусом «не отправлено».
  2. Worker выбирает пачку с `LIMIT`, отправляет на сервер.
  3. **Только при успешном ответе** (`response.isSuccessful()`) удаляет отправленное.
  4. При ошибке — записи остаются в БД и будут отправлены позже.
- При добавлении новой таблицы:
  - поднять `DATABASE_VERSION` в `DatabaseHelper`;
  - добавить `CREATE TABLE` в `onCreate` **и** ветку в `onUpgrade`
    (иначе у существующих устройств таблица не появится);
  - обернуть изменение схемы в транзакцию.
- Каждое чтение `Cursor` закрывать (`cursor.close()`); массовые операции — в транзакции
  (`beginTransaction` / `setTransactionSuccessful` / `endTransaction`).
- **Замечание:** официальный гайд Cline упоминает Room — это предпочтительный ORM для Android.
  Текущий код использует прямой SQLite, поэтому **новые таблицы в рамках существующей схемы
  реализуем в текущем стиле** (`DatabaseHelper` + класс-таблица), чтобы не смешивать две схемы
  в одной БД. Полный переход на Room — отдельная задача, требующая согласования
  (см. `memory-bank/progress.md`).

### 1.3. Секреты — только Keystore / EncryptedSharedPreferences

- **КАТЕГОРИЧЕСКИ ЗАПРЕЩЕНО хранить секреты в обычных `SharedPreferences`,
  в исходном коде, в `strings.xml`, в `BuildConfig` или в открытых файлах.**
  К секретам относятся: токены, пароли, ключи подписи, `LIBRARY_API_KEY`,
  `REQUEST_SIGNATURE`, любые учётные данные.
- Для секретов использовать **одно из двух:**
  - **`EncryptedSharedPreferences`** (`androidx.security:security-crypto`) — для пар «ключ-значение»;
  - **Android Keystore** (`KeyStore.getInstance("AndroidKeyStore")`) — для криптографических
    ключей и операций шифрования/подписи.
- Ключ шифрования создавать в Keystore с явными параметрами
  (`KeyGenParameterSpec` с `setRandomizedEncryptionRequired(true)`).
- В `SettingsHelper` чувствительные значения хранить **только** через защищённое хранилище;
  открытые `SharedPreferences` — исключительно для несекретных настроек
  (URL, ID устройства, флаги конфигурации).
- При логировании (включая `RemoteLogger` и `android.util.Log`) **никогда**
  не выводить секреты — даже частично, даже в debug-сборке.
- **Существующий техдолг:** `REQUEST_SIGNATURE` и `LIBRARY_API_KEY` захардкожены в
  `app/build.gradle`. Не тиражировать этот подход; при касании темы — предложить вынос
  в защищённое хранилище и сообщить владельцу (см. `04-security-mdm.md`).

---

## 2. Правила кода (Java, Android)

1. **Совместимость:** Java 8 (`sourceCompatibility = VERSION_1_8`), `minSdk 16`.
   Не использовать API выше уровня без проверки `Build.VERSION.SDK_INT`.
2. **Компоненты:** активити — `AppCompatActivity`; уважать существующий `singleInstance`
   launchMode у `MainActivity`; не менять поведение лаунчера без явной задачи.
3. **Контекст:** в долгоживущих объектах и Worker'ах хранить `getApplicationContext()`,
   а не `Activity` (иначе утечка памяти).
4. **Сеть:** только через `ServerService` (Retrofit). Не создавать «свой» HTTP-клиент.
   Для доступа к сервису — `ServerServiceKeeper.getServerServiceInstance(context)` и
   `getSecondaryServerServiceInstance(context)` (fallback на вторичный сервер обязателен).
5. **Обработка ошибок:** сетевые вызовы оборачивать в try/catch; при ошибке — пробовать
   secondary-сервер, затем логировать через `RemoteLogger` и возвращать ошибочный статус.
   Не «глотать» исключения молча в новом коде.
6. **Таймауты:** использовать `Const.CONNECTION_TIMEOUT`; не задавать бесконечные таймауты.
7. **Логирование:** через `RemoteLogger.log(context, Const.LOG_*, message)`, а не
   `Log.i` напрямую — иначе запись не попадёт в серверные логи. Учитывать, что запись
   уйдёт на сервер **только если подходит под правило логирования**.
8. **UI-безопасность:** после `dpm`-операций (factory reset, reboot, lock) обязательно
   сначала подтверждать действие на сервере, затем выполнять (см. `Confirm*Task`).
9. **Локализация:** пользовательские строки — в `res/values/strings.xml` (+ `-ru`),
   не хардкодить в Java.
10. **Разрешения:** не запрашивать разрешения, не нужные задаче; для Device Owner API
    проверять `Utils.isDeviceOwner(context)`.
11. **Двухсерверность:** сохранять паттерн «primary → secondary» в любом новом сетевом коде.
12. **Стиль:** CamelCase, SOLID, DRY; избегать God-классов (`MainActivity` уже большой —
    новую логику выносить в отдельные хелперы/воркеры).
13. **Снимок экрана (B3) требует включённого accessibility-сервиса, и сервис включается
    ПРОГРАММНО.** Команда `requestScreenshot` выполняется через
    `AccessibilityService.takeScreenshot()`, поэтому на устройстве обязан быть активен
    `CheckForegroundAppAccessibilityService` (`enabled_accessibility_services` +
    `accessibility_enabled = 1`).
    - **Включение делает сам клиент** через `util/AccessibilityServiceHelper`
      (`ensureEnabled(context)`), а не развёртывание руками. Точки вызова:
      `MainActivity.startServices()`, `ServiceHelper.startServices()`,
      `ConfigUpdater.updateRemoteLogConfig()` (самовосстановление на каждой синхронизации).
    - **Почему `SystemUtils.autoSetAccessibilityPermission` НЕ подходит** (и был
      исправлен): он писал в настройку **одну строку вместо списка**, то есть при
      включении сервиса aPuppet сносил все остальные — включая собственный сервис MDM,
      а с ним и «снимок экрана». Теперь он **объединяет** список (`merge` + сохранение
      флагов чужих сервисов) и возвращает `boolean`. Перезапись списка целиком —
      **запрещённый приём**: значение — общий системный список (сервисы вендора, средства
      доступности для людей с ограниченными возможностями).
    - **Требуется `WRITE_SECURE_SETTINGS`** (объявлена в манифесте; protection level
      `signature|privileged|development`). Выдаётся **при развёртывании** один раз:
      `adb shell pm grant kz.qurity.mdm.launcher android.permission.WRITE_SECURE_SETTINGS`.
      Проверено на production user-build (`ro.build.type=user`, `ro.debuggable=0`):
      `pm grant` проходит, **разрешение переживает обновление APK**. Без разрешения
      приложение **не падает** — `AccessibilityServiceHelper` возвращает `false` и пишет
      `WARN`, а `MainActivity` показывает прежний диалог (ручное включение).
    - **Почему не Device Policy API:** `DevicePolicyManager.setSecureSetting` без
      `WRITE_SECURE_SETTINGS` выдать нельзя — `ENABLED_ACCESSIBILITY_SERVICES` отсутствует
      в `SECURE_SETTINGS_DEVICEOWNER_ALLOWLIST` (проверено по AOSP), вызов даёт
      `SecurityException`. `setPermittedAccessibilityServices` только **разрешает** сервис,
      но не включает его.
    - **Логика списка вынесена в чистые функции** и покрыта тестами
      (`AccessibilityServiceHelperTest`, 13 тестов): объединение без потери чужих сервисов
      и их флагов, идемпотентность, удаление вместе с флагом.
    - Проверка готовности устройства: `adb shell dumpsys accessibility | grep -A1 QMDM` →
      у bound-сервиса `isDefault=true` и `capabilities=129`
      (128 = `CAN_TAKE_SCREENSHOT`, 1 = `CAN_RETRIEVE_WINDOW_CONTENT`); отсутствие 128
      означает, что `android:canTakeScreenshot="true"` не применён и снимок не сработает.


---

## 3. Что НЕ делать

- ❌ Не хранить секреты в SharedPreferences / исходниках / BuildConfig.
- ❌ Не писать фон на `AsyncTask` / `Thread` / `IntentService`.
- ❌ Не удалять записи из очереди до подтверждённого успеха отправки.
- ❌ Не выполнять `factory_reset` / `wipe_data` / `reboot` без подтверждения пользователя.
- ❌ Не читать и не логировать содержимое `local.properties`, `*.jks`, `*.keystore`
  (см. `04-security-mdm.md`).
- ❌ Не менять `applicationId`, `sharedUserId`, `namespace` без согласования — это ломает
  совместимость с уже развёрнутыми устройствами и provisioning.
- ❌ Не отключать проверку целостности файлов (checksum) и подписи APK.
- ❌ Не добавлять `TRUST_ANY_CERTIFICATE = true` в production-конфигурацию.

---

## 4. Чек-лист перед завершением задачи (Android)

- [ ] Сборка проходит: `.\gradlew.bat :app:compileMasterReleaseJavaWithJavac`
- [ ] Unit-тесты проходят: `.\gradlew.bat :app:testMasterReleaseUnitTest`
- [ ] Новая фоновая работа реализована через WorkManager (или `BackgroundRunner` — см. §2.1).
- [ ] Новые данные, требующие надёжности, хранятся в SQLite-очереди.
- [ ] Схема БД: `DATABASE_VERSION` поднят, `onCreate` + `onUpgrade` обновлены.
- [ ] Секреты не добавлены в код/SharedPreferences.
- [ ] Сетевые вызовы используют `ServerService` + fallback на secondary.
- [ ] Логи пишутся через `RemoteLogger`.
- [ ] Опасные операции требуют подтверждения пользователя.
- [ ] Системные настройки меняются **объединением**, а не перезаписью
      (`AccessibilityServiceHelper.addComponent` — эталон; см. §2.13).
