# План — поддержка пакетов APKS / XAPK / APKM (split-APK bundle)

> **Версия:** 1.0 · **Дата:** 2026-12-10 · **Статус:** реализация
> **Автор спеки:** скилл `tech-spec-writer` (режим В — внутренний Tech Spec).
> **Связанные правила:** `.clinerules/03-api-contracts.md` §4.5, `.clinerules/01-android-client.md` §2,
> `.clinerules/04-security-mdm.md` §2/§5, `memory-bank/techContext.md` §1.2.

---

## 1. Задача и мотивация

Сегодня QMDM принимает **только одиночный `.apk`**:

| Слой | Факт (проверено по коду) | Ограничение |
|---|---|---|
| Панель | `<input accept=".apk">` (`pages/Applications.tsx`, 2 места) | файл с другим расширением нельзя выбрать |
| Backend | `POST /api/files/upload-apk-info` → `net.dongliu.apk.parser.ApkFile` по загруженному файлу | на **ZIP-контейнере** (`apks/xapk/apkm`) парсер падает → метаданные теряются (best-effort catch) |
| Android | `InstallUtils.silentInstallApplication` — ветка **только** `endsWith(".xapk")`; `XapkUtils` умеет распаковать `.xapk` | `.apks`/`.apkm` качаются, но устанавливаются как **одиночный APK** → `INSTALL_FAILED_INVALID_APK` (split-приложения не содержат base) |

**Следствие для администратора.** Приложения, распространяемые только split-пакетами
(Chrome, YouTube, карты, большинство современных сборок из APKPure/APKMirror/AAB),
**невозможно доставить** через панель.

**Цель.** Дать возможность загрузить в панель и установить на устройство приложение в любом из
трёх форматов: **APKS** (bundletool/AAB), **XAPK** (APKPure), **APKM** (APKMirror).

---

## 2. Форматы (что внутри)

Все три — **ZIP-контейнеры**, содержащие один base-APK и 0..N split-APK:

| Формат | Расширение | Опознавательные файлы внутри | Как определяется base |
|---|---|---|---|
| **APKS** | `.apks` | `toc.pb` (protobuf, не парсим), `splits/*.apk` | по имени: `base-master.apk` (bundletool), иначе `base.apk` |
| **XAPK** | `.xapk` | `manifest.json` (`split_apks: [{file, id}]`) | запись с `id == "base"` |
| **APKM** | `.apkm` | `meta.sai_v2.json` (SAI v2, `split_apks: [{file, id}]`), `info.json` | запись с `id == "base"`; иначе — эвристика |

**Почему base обязан называться `base.apk` в сессии `PackageInstaller`.** Платформа различает
base и split по атрибуту `split` в манифесте, но конвенция имён сессии (`base.apk` + split-имена) —
то, чем пользуются практические установщики (SAI, bundletool). Текущий `XapkUtils` пишет файлы
**под их именами из ZIP** (`com.foo.bar.apk`, `config.arm64_v8a.apk`) — работает не всегда.
В новой реализации base пишется как `base.apk`, split — под своим split-id.

---

## 3. Принятые решения (и почему)

| # | Решение | Почему |
|---|---|---|
| 1 | **Определение формата по расширению + sniff ZIP-магии** (`PK\x03\x04`) | расширения три; sniffing защищает от переименования |
| 2 | **`base.apk` в сессии** (переименование при записи) | соответствие конвенции платформы/установщиков |
| 3 | **Base и split-id из `manifest.json`/`meta.sai_v2.json`**, иначе — по имени (`base-master.apk`, `base.apk`, не-`config.*`) | обфусцированные APKM (`0.apk`,`1.apk`) без манифеста неразличимы |
| 4 | **Защита от Zip Slip обязательна** (нормализация, отказ `..`/абсолютных/`\`/управляющих) | текущий `XapkUtils.extract` пишет по `entry.getName()` **без проверки** (`04-security-mdm.md` §2.4) |
| 5 | **Защита от ZIP-бомбы**: лимиты числа записей и суммарного распакованного размера | контейнер от клиента = недоверенный ввод |
| 6 | **Схему БД не меняем**: формат определяется по расширению URL | миграция не нужна; `Application.url` уже строка |
| 7 | **Метаданные контейнера** считаем из **base-APK** (`apk-parser`), `archType` — best-effort из имён split | панель заполняет поля как для одиночного APK |
| 8 | **Non-Device-Owner путь** (`ACTION_VIEW`) для контейнера — управляемая деградация (WARN + `onInstallError`) | нельзя «показать» ZIP пользователю; иначе поставилась бы только base-часть, и приложение сломано |
| 9 | Ответ `upload-apk-info` расширяется **аддитивно** (`bundle`, `splitCount`, `archType`) | контур `/api/**` внутренний; `api-surface.txt` не меняется (форма маршрута та же) |

---

## 4. Изменения по слоям

### 4.1. Backend

| Артефакт | Изменение |
|---|---|
| `util/SplitApkBundle.java` (**новый**, чистый) | `isBundleName`, `isSafeEntryName`, `detectZip`, `parseBundleManifest` (Jackson), `pickBaseEntry`, `guessArchType`, лимиты |
| `service/ApkInspectionService.java` (**новый**) | вскрытие ZIP с лимитами, извлечение base во временный файл, `apk-parser` по base, signature checksum по base, всегда удаляет temp |
| `controller/FileUploadController.java` | `upload-apk-info`: если контейнер → метаданные из base; в ответ `bundle=true`, `splitCount`, `archType` |
| `test/.../util/SplitApkBundleTest.java` (**новый**) | имя→формат, base из `manifest.json`, эвристики, отказ небезопасных имён, лимиты |

**Сохранение поведения:** одиночный `.apk` обрабатывается прежним путём (ответ не меняется,
добавляется лишь `bundle=false`).

### 4.2. Frontend

| Файл | Изменение |
|---|---|
| `api/files.ts` | в `ApkUploadInfoResponse` + `bundle?`, `splitCount?`, `archType?` |
| `pages/Applications.tsx` | `accept=".apk,.apks,.xapk,.apkm"` (2 места), подсказка формата, предзаполнение `archType` из ответа |
| `types/index.ts` | без изменений (архитип уже union; ответ валидируется guard-ом) |

### 4.3. Android-клиент

| Артефакт | Изменение |
|---|---|
| `util/SplitApkPolicy.java` (**новый**, без Android-зависимостей) | `isBundleFileName`, `isSplitEntry`, `pickBaseEntry` (manifest.json/sai_v2), `sanitizeEntryName`, `sessionWriteName`, лимиты |
| `util/SplitApkUtils.java` (**новый**) | безопасная распаковка + установка `PackageInstaller` (base→`base.apk`); производная от `XapkUtils` (атрибуция в шапке) |
| `util/XapkUtils.java` | **удаляется** (логика полностью заменена) |
| `util/InstallUtils.java` | ветки `.xapk` → `SplitApkPolicy.isBundleFileName` + `SplitApkUtils`; non-DO путь — деградация |
| `test/.../util/SplitApkPolicyTest.java` (**новый**) | расширения, base из манифеста, эвристики, Zip Slip, mapping имён сессии |

### 4.4. Контракт и правила

- `03-api-contracts.md` §4.5 — поля ответа `upload-apk-info` (`bundle/splitCount/archType`); §3.1 — `Application.url` может указывать на контейнер.
- `01-android-client.md` — новый пункт §2.27 «Split-пакеты (APKS/XAPK/APKM)».
- `api-surface.txt` — **не меняется** (маршруты те же).

---

## 5. Критерии готовности

1. Панель принимает `.apk/.apks/.xapk/.apkm`; для контейнера поля пакета/версии заполняются автоматически.
2. Backend не падает на контейнере, отдаёт метаданные base-APK; небезопасные имена и ZIP-бомба отклоняются.
3. Клиент ставит split-пакет (base + splits) сессией `PackageInstaller`; base записан как `base.apk`.
4. Zip Slip невозможен (тест с записью `../../x`).
5. Тесты: backend `gradlew test`; клиент `:app:testMasterReleaseUnitTest` + `lintMasterRelease` + `assembleMasterRelease`; панель `typecheck:all` + `lint`.
6. Сквозной прогон на `RF8N90KMN9J`: загрузка контейнера в панель → установка на устройство → приложение запускается, 0 FATAL.

---

## 6. План выкатки

backend → frontend → APK на устройство (`adb install -r`) → прогон. Перед выкаткой — бэкап исходников
и safety-тег образа `pre_apks_<stamp>` (`.clinerules/00-project-rules.md` §3 п.8).

---

## 7. Открытые вопросы / принятые допущения

1. **`toc.pb` не парсится** (protobuf без генерации классов) → для APKS base определяется по имени.
2. **Проверка подписи APK при установке** на клиенте не выполняется — существующее поведение, вне рамок.
3. **OBB-файлы** внутри XAPK (игры) не устанавливаются: доставка `obb` — отдельная подсистема;
   splits ставятся, ресурсы не переносятся, в лог пишется WARN.

