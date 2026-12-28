# План (Tech Spec): Реальная иконка приложения в предпросмотре + плавающее схлопываемое окно эмулятора

> **Статус:** спецификация (перед реализацией). Затрагивает **2+ слоя** (backend API + frontend),
> поэтому оформлена по правилу `.clinerules/00-project-rules.md` §3.6 (скилл `tech-spec-writer`).
> **Версия:** 1.0 · **Дата:** 2026-12-27 · **Область:** веб-панель (`frontend/`) и backend (`backend/`).
> Контур устройств (`/rest/**`) и Android-клиент **не меняются**.

---

## 1. Задача (от владельца)

1. **Реальные иконки приложений в эмуляторе.** Сейчас в «живом предпросмотре экрана» на рабочем столе
   приложения рисуются буквенным фолбэком («Q», «C») — нужно показывать **настоящую launcher-иконку**.
2. **Плавающее схлопываемое окно эмулятора поверх всех окон.** Правая колонка 320 px сужает форму и
   «роняет» вёрстку (таблицы, карточки); эмулятор должен стать отдельным плавающим окном, которое
   можно свернуть в кнопку и которое не ломает содержимое страницы.

---

## 2. Факты по коду (основание, «никаких догадок»)

| # | Факт | Источник |
|---|---|---|
| F1 | Предпросмотр — чистая функция + компоненты: `mapConfigToPreviewState` | `frontend/src/utils/configPreview.ts` |
| F2 | Иконка в эмуляторе берётся из `PreviewApp.iconUrl` = `formData.applications[].iconUrl` (per-config, V51) — почти всегда пусто | `configPreview.ts:273`, `ConfigurationForm.tsx:552,736` |
| F3 | Каталог `Application.iconUrl` у **всех** приложений = `null` (проверено через `GET /api/applications` на контуре) | `frontend/src/api/applications.ts`, `backend/dto/ApplicationResponse.java:14` |
| F4 | Инвентарь устройства иконки **не отдаёт** (нет поля) | `backend/src/main/java/com/qmdm/dto/app/AppEntryDto.java` |
| F5 | APK-инспекция читает `ApkMeta`, иконку **не** извлекает | `backend/.../service/ApkInspectionService.java` |
| F6 | Библиотека `net.dongliu:apk-parser:2.6.10` **умеет** иконки: `AbstractApkFile.getIconFile()→Icon`, `getAllIcons()→List<IconFace>`; `Icon.getData():byte[]`, `getDensity():int`, `isFile():boolean` | `javap` по `apk-parser-2.6.10.jar` (build.gradle:117) |
| F7 | Ответ `upload-apk-info` уже возвращает метаданные (`packageName`, `name`, `archType`, …) | `FileUploadController.uploadApkInfo` |
| F8 | Сплит-экран: `lg:grid-cols-[minmax(0,1fr)_320px]`, панель `lg:sticky lg:top-24` | `ConfigurationForm.tsx:1156,3049` |
| F9 | На контуре форма сужается до **744 px**, таблица внутри = **896 px**; панель (bottom=1160) уходит за закреплённый футер (viewportH=826) — CDP-замер 2026-12-27 | `temp/layout_probe/*`, `temp/cp.out` |

**Решение владельца (2026-12-27):** иконку извлекает **сервер при загрузке APK** и сохраняет как
URL иконки приложения (`Application.iconUrl`), который применяется ко всем конфигурациям (вариант 3).


---

## 3. Требования (измеримые)

| ID | Требование | Критерий приёмки |
|---|---|---|
| **R1** | При загрузке одиночного APK через `POST /api/files/upload-apk-info` сервер извлекает launcher-иконку и возвращает её публичный URL в поле ответа `iconUrl` | Для APK с обычной иконкой ответ содержит непустой `iconUrl`, файл доступен `GET` по этому URL (200, `image/*`) |
| **R2** | Файл иконки сохраняется в каталог загрузок рядом с APK; имя файла — **только** сгенерированное (`SafeFileNamePolicy`), не из ввода | В каталоге `uploads/**` появляется `*.png` (или исходное расширение), имя = UUID |
| **R3** | При невозможности извлечь иконку (adaptive-icon XML, нет иконки, повреждённый APK) загрузка APK **не падает**, `iconUrl` отсутствует | Ответ `200`, поля `iconUrl` нет; в лог — `WARN` без содержимого |
| **R4** | Ограничения недоверенного APK: размер распакованной иконки ≤ `256` КБ, принимаются только целые PNG/JPEG/WebP (magic bytes); иначе — пропуск | Проверено unit-тестом на «гигантской»/битой иконке |
| **R5** | При создании приложения из ответа загрузки каталог сохраняет `Application.iconUrl` | `GET /api/applications` возвращает непустой `iconUrl` у загруженного приложения |
| **R6** | Эмулятор берёт иконку: `iconText/iconUrl` связи → **каталог по id** → буква | Приложение из каталога с `iconUrl` рисует `<img>`, без — букву |
| **R7** | Эмулятор — **плавающее** окно поверх содержимого (`position: fixed`, высокий z-index), **сворачиваемое** в кнопку; не занимает колонку формы | Форма занимает **всю ширину**; кнопка «показать/скрыть»; состояние сохраняется в `sessionStorage` |
| **R8** | Плавающее окно перетаскивается за заголовок (мышь + тач), позиция удерживается в границах вьюпорта и сохраняется | Drag работает по гайду `drag`; после перезагрузки позиция сохраняется |
| **R9** | Окно доступно: `role="dialog"`/`aria-label`, кнопка с `aria-pressed`, закрытие `Esc`, фокус не ломается | Проверено CDP-пробой |

**Не входит в объём:** извлечение иконки системных приложений (нет APK), OBB-иконки, история иконок,

---

## 4. Инженерная спецификация

### 4.1. Backend

| Артефакт | Изменение |
|---|---|
| `ApkInspectionService.ApkMetadata` | Новое поле `iconBytes` (`byte[]`, `null` допустим) и `iconExt` (`String`, напр. `png`) |
| `ApkInspectionService` | Приватный `readIcon(ApkFile)`: `getAllIcons()` → выбрать с максимальным `getDensity()` и `isFile()==true` и непустым `getData()`; ограничить `MAX_ICON_BYTES = 256*1024`; расширение по magic bytes (`89 50 4E 47`→png, `FF D8 FF`→jpg, `RIFF….WEBP`→webp); иначе `null` |
| `FileUploadController.uploadApkInfo` | Сохранить иконку рядом с APK (новый `saveIcon`), вернуть `iconUrl` в ответе |
| `SafeFileNamePolicy` | Использовать существующий (UUID + проверенное расширение) — имя иконки **не** из ввода |

**Ограничения безопасности (`04-security-mdm.md` §2):** APK — недоверенный; лимит размера иконки;
запись только в `uploads/`; проверка magic bytes; при сбое — `null`, без исключения наружу.

### 4.2. Frontend

| Артефакт | Изменение |
|---|---|
| `configPreview.ts` | Без новых полей: эффективный `iconUrl` вычисляется в `ConfigurationForm` и передаётся в `ConfigPreviewAppInput.iconUrl` |
| `ConfigurationForm.tsx` | При построении `previewState` объединять `formData.applications` с каталогом: `iconUrl = app.iconUrl \|\| catalogById[id]?.iconUrl \|\| ''`. Сплит-экран заменить на форму во всю ширину |
| `ConfigPreviewPanel.tsx` | Обернуть в **плавающее схлопываемое окно**: `position: fixed`, кнопка-переключатель, drag за заголовок |
| `DevicePreviewEmulator.tsx` | Без изменений логики (иконку получает из `state.apps[].iconUrl`) |

Плавающее окно: гайд `drag` (посвящённый handle, `setPointerCapture`, клампинг через единый
`moveTo`, `cursor: grab/grabbing`, `touch-action: none`, `user-select: none`), `position: fixed`,
`aria-label`, кнопка-переключатель с `aria-pressed`, `Esc` для сворачивания.

---

## 5. Матрица трассируемости

| Требование | Реализация | Метод проверки | Критерий |
|---|---|---|---|
| R1 | `ApkInspectionService` + `FileUploadController` | unit (mock) + ручная загрузка APK | `iconUrl` непустой, `GET` → 200 |
| R2 | `SafeFileNamePolicy` | unit | имя = UUID, вне ввода |
| R3 | try/catch в `readIcon` | unit (APK без иконки) | `200`, нет `iconUrl`, есть WARN |
| R4 | лимит + magic bytes | unit | > 256 КБ / битая → пропуск |
| R5 | `ApplicationService`/`ApplicationMapper` | unit | `GET /api/applications` → `iconUrl` |
| R6 | `ConfigurationForm` merge | CDP-проба (эмулятор) | `<img>` вместо буквы |
| R7 | `ConfigPreviewPanel` floating | CDP-проба | форма во всю ширину, кнопка работает |
| R8 | drag по гайду | CDP-проба | перетаскивание, позиция сохранена |
| R9 | aria/Esc | CDP-проба | доступно, Esc сворачивает |

---

## 6. Риски и как их снимаем

| Риск | Снятие |
|---|---|
| Повреждённый/огромный APK роняет загрузку | Лимит 256 КБ, magic bytes, `null`-fallback |
| `getAllIcons()` дорого по памяти | Читаем иконку один раз при загрузке; APK и так разбирается |
| Adaptive-icon XML (`isFile()==false`) | Пропускаем, берём другой элемент списка или `null` |
| Contract Guard: форма маршрутов | Маршрут `upload-apk-info` **не меняется**, только аддитивное поле ответа → `api-surface.txt` без диффа |
| Правки затронут вёрстку других страниц | Меняется только `ConfigurationForm`/`ConfigPreviewPanel` |

---

## 7. План выкатки

1. **Backend:** `compileJava` + `test` → тег `pre_previewicon_be_<ts>` → `docker compose up -d --build backend` → пост-проверки (`healthy`, `/api/**`→401).
2. **Frontend:** `typecheck:all`/`lint`/`build` → тег `pre_previewfloat_fe_<ts>` → заливка `frontend/src` → `up -d --build frontend` → панель `200`.
3. **Прогон на контуре:** загрузить APK в панели → проверить `iconUrl`; открыть конфигурацию → эмулятор показывает реальную иконку; float-окно сворачивается/перетаскивается.
4. Откат: вернуть образы `pre_*` (миграций нет — откат кода ничего не требует).

---

## 7.1. Результат выкатки и проверки (2026-12-27) — ✅ ВЫПОЛНЕНО

- **Локальная валидация:** backend `compileJava` ✅ + `test` **BUILD SUCCESSFUL** (EXIT=0);
  frontend `typecheck:all` ✅, `lint` (0 problems) ✅, `vite build` ✅ (`✓ built in 59.52s`).
  `api-surface.txt` **без диффа** (форма маршрутов не менялась — только аддитивное поле `iconUrl`).
- **Выкатка:** safety-теги `qmdm-backend:pre_previewicon_be_20261227-221732`,
  `qmdm-frontend:pre_previewfloat_fe_20261227-221732`; бэкапы `previewicon_be_backup_*`, `previewfloat_fe_backup_*`.
  **Инцидент (пойман):** первый `tar -xzf --overwrite` backend распаковался не в тот каталог
  (`$root` вместо `$root/backend`) → файл не изменился (`getAllIcons` = 0, 9618 байт, Dec 10);
  исправлено повторной распаковкой из `$root/backend` + проверкой `grep` (14088 байт).
  Урок deploy.md §2.2 подтверждён: **проверять содержимое файла, а не код возврата распаковки.**
- **Пост-проверки:** `qmdm-backend Up (healthy)`, `Started QmdmApplication`, `/actuator/health` = **UP**
  (db/redis/disk/ping); `qmdm-frontend Up`; панель **200**, `/api/**` анонимно **401**;
  served-чанк `ConfigurationForm-CrHOUH_x.js` содержит `drag-handle`, `qmdm.preview.pos`,
  `qmdm.preview.collapsed`, `<img>`-ветку иконки.
- **Живой UI-прогон (Chrome+CDP, `temp/float_mini.mjs`, `temp/float_verify.mjs`):**
  форма **во всю ширину** (`formWidth=1088`, родитель `max-w-6xl mx-auto` — правой колонки 320px нет);
  окно предпросмотра **`position: fixed`, `z-index: 50`** (плавающее); клик «Свернуть предпросмотр» →
  окно исчезает, появляется **кнопка-пилюля** `fixed z-50 … rounded-full bg-indigo-600`,
  `sessionStorage['qmdm.preview.collapsed']='1'`; разворот возвращает окно.
- **E2E извлечения иконки (`temp/icon_e2e.mjs`, `temp/icon_check.mjs`):**
  `POST /api/files/upload-apk-info` (шумомер APK) → **200**, `packageName=kz.qurity.shumomer`,
  **`iconUrl=https://qmdm.qrity.kz/files/apk/<uuid>.webp`**; файл на диске **19 552 Б**,
  `fetch` → **200** `image/webp`, `<img>` грузится **192×192** (R1–R4 подтверждены).
  Пробный файл иконки удалён (не осталось мусора).
- **ОСТАЛОСЬ (за владельцем):** при **повторной загрузке APK в разделе «Приложения»** панель
  запишет `iconUrl` в каталог (`Application.iconUrl`) — после этого реальная иконка появится
  в эмуляторе и применится ко всем конфигурациям (R5/R6). Иконка **системных** приложений
  (без APK) остаётся буквенной — вне объёма.

---

## 7.2. Доработка по замечаниям владельца (2026-12-28) — ✅ ВЫПОЛНЕНО

Замечания: (1) при снятом «Запускать с другим лаунчером» соблюдать «Порядок»; (2) «Альбом»
не помещается в окно; (3) предпросмотр растянуть по вертикали; (4) не отображается иконка Certex VPN.

### а) Иконка Certex VPN — НАЙДЕНА РЕАЛЬНАЯ ПРИЧИНА (дефект backend)
`apk-parser` `getAllIcons()` для APK с **adaptive-icon** (`res/mipmap-anydpi-v21/ic_launcher.xml`)
возвращает **шесть** записей: пять PNG (плотности 160…640) **и одну XML** — при обращении к
последней (`isFile()`/`getData()`) библиотека **бросает исключение**. Прежний `readIcon()`
вызывал `face.isFile()` **внутри общего `try`**: исключение прерывало цикл и уходило во внешний
`catch` → `readIcon` возвращал `null` → **иконки нет вовсе** (хотя PNG в APK есть).
Подтверждено диагностикой (`IconDiagnosticTest`, `getAllIcons().count=6`, исключение на 6-й записи)
и прогоном реального сервиса: `iconBytes=15111 iconExt=png` после фикса.
**Исправлено:** проверка каждой записи — в **своём** `try/catch` (сбойная запись пропускается,
остальные PNG продолжают обрабатываться). Это касается **любого** приложения с adaptive-icon,
то есть сколько бы APK владелец ни перезагружал — без правки иконка не появилась бы.
После выкатки: `upload-apk-info` для `kz.gamma.certexvpn` → **200 + `iconUrl` (.png)`;
каталог обновлён (`PUT /api/applications/102`, `savedIconUrl` = извлечённая);
в эмуляторе — `Certex VPN hasImg:true`.

### б) «Порядок» приложений (`sortOrder`)
`mapConfigToPreviewState` собирал сетку в порядке массива `formData.applications`. Теперь порядок —
по `sortOrder` (`ConfigurationForm` → «Порядок»), с дефолтом `DEFAULT_SORT_ORDER = 20` и стабильной
сортировкой (`[...input.applications].sort(...)`), добавлено поле `sortOrder?` в `ConfigPreviewAppInput`.
Проверено: сетка `Chrome(0), Certex(0), ntfy(0), …, Ping&Net(2), Adal(12)` — совпала с порядком
из `GET /api/configurations/{id}`.

### в) «Альбом» не помещался в окно (дефект CSS)
Корпус задавался **фиксированной** шириной (`LANDSCAPE.width = 620`), а панель — 340px. Комбинация
`aspect-ratio` + `max-width:100%` + `max-height:100%` в альбоме берёт ширину из высоты и снова
вылезает (гайд `responsive-design`). **Решение:** корпус вписывается в область **замером**
(`useFitBox` на `ResizeObserver`): подбирается наибольший прямоугольник заданного соотношения,
целиком помещающийся в контейнер. Проверено: альбом `314×145`, портрет `246×532`, оба
`frameFitsWidth/Height = true`.

### г) Предпросмотр растянут по вертикали
Окно панели стало `flex flex-col` и растягивается от своей верхней границы до нижнего края
вьюпорта: класс `.preview-float-window` в `index.css` (`height: calc(100dvh - var(--preview-top) - 12px)`,
`--preview-top` задаёт компонент; `vh`-фолбэк). Контент — `flex-1 min-h-0`. Проверено:
окно `top:75, bottom:814, height:739`, `bottomGap:12` (viewport 826).

### д) Валидация и выкатка
backend `compileJava`+`test` ✅; frontend `typecheck:all`+`lint`(0)+`build` ✅.
Выкачено: `pre_iconfix_be_*`/`pre_iconfix_fe_*`; backend `healthy`, чанк
`ConfigurationForm-C6fFuPu5.js` содержит `ResizeObserver`+`drag-handle`; панель **200**,
`/api/**` анонимно **401**. Живой прогон Chrome+CDP — все четыре пункта подтверждены.
**Инженерный урок:** редактор в этой сессии дважды «откатывал» часть правок в файлах — после
каждого набора правок **сверять содержимое на диске** (`Select-String`), а не доверять только
возврату инструмента; то же правило действовало для распаковки `tar` на сервере.

---

## 7.3. Второй раунд замечаний (2026-12-28) — ✅ ВЫПОЛНЕНО

Замечания владельца: (1) «Альбом» не поворачивал корпус — изображение лишь **урезалось**;
(2) иконки приложений **не помещались**; (3) окно «Открыть крупно» мало; (4) кнопки-переключатели
занимали место — сделать иконками.

### а) Настоящий поворот корпуса (это была не «урезанная картинка», а отсутствие поворота)
Прежний код задавал корпусу **соотношение сторон** (`aspect-ratio`) и менял только размеры, а
**разметка внутри оставалась портретной**: сетка `grid-cols-4`, статус-бар и навигация рассчитаны
на узкий экран. Поэтому «Альбом» выглядел как обрезка портретного экрана.
**Решение — «дизайн-размер + CSS-масштаб»:** экран рисуется в фиксированных дизайн-пикселях
(`SCREEN_SIZE`: портрет `200×433`, альбом `433×200` — тот же корпус, повёрнутый), а целиком
масштабируется `transform: scale(k)` (`useFitScale` + `ResizeObserver`; `k` подобран замером).
Разметка внутри **перестраивается под новую ширину/высоту**: сетка в альбоме — `grid-cols-6`,
иконки/подписи/статус-бар меньше, навигация компактнее. Проверено: `frameRatio 0.48 → 2.09`,
`cols 4 → 6`.

### б) Иконки помещаются
В альбоме больше колонок и меньше элементы (иконка `28` против `36` в портрете), сетка получила
`overflow-y-auto` (лишнее прокручивается, а не обрезается). Проверено в обоих режимах:
`visibleInScreen = 9 из 9`, `scrollable = false`.

### в) «Открыть крупно» больше
Диалог: `max-w-5xl w-[92vw]`, тело `h-[85dvh] max-h-[900px]` (было `max-w-sm` / `80vh` / `720px`).
Дополнительно: `useFitScale` дозамеряет контейнер по `requestAnimationFrame` — `<dialog>` получает
размер **после** первого кадра, из-за чего ранее масштаб оставался `1`. И **ориентация стала
общей**: состоянием владеет `ConfigPreviewPanel` и передаёт его в оба экземпляра эмулятора
(`orientationOverride`/`onOrientationChange`), поэтому «Альбом», выбранный в панели, действует и в
«крупно». Проверено: диалог `1024×702`, кадр **`992×475`** (альбом, 6 колонок) — корпус заполняет окно.

### г) Кнопки-переключатели → иконки
`ModeSwitcher` (режимы: рабочий стол/блокировка/шторка) и `OrientationToggle` (портрет/альбом) —
**только иконки** (`aria-label` + `title` обязательны для доступности; состояние — `aria-current`/
`aria-pressed`). Вертикаль, отданная под корпус, выросла.

### д) Валидация и выкатка
frontend `typecheck:all` + `lint` (0) + `build` ✅; выкачено (`pre_rotate_fe_*`); панель `200`,
`/api/**` анонимно `401`; чанк `ConfigurationForm-CBsHgqZ2.js` содержит `ResizeObserver`/`drag-handle`.
Пост-проверка живым прогоном Chrome+CDP — все четыре пункта подтверждены.




---

## 8. Затронутые правила

- `.clinerules/03-api-contracts.md` §4.5 (ответ `upload-apk-info` — аддитивное поле `iconUrl`).
- `.clinerules/06-frontend-modern-web.md` §2/§3 (гайд `drag`, нативные стандарты), §4 (строгая типизация).
- `.clinerules/04-security-mdm.md` §2 (недоверенный ввод), §8 (чек-лист).
- `.clinerules/02-server-backend.md` §1-2, §7 (слои, валидация, чек-лист).

изменение контура `/rest/**`.
