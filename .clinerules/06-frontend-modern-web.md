# 06 — Frontend: Modern Web Guidance (Google Chrome)

**Область применения:** `frontend/**` — любой UI-код (React-компоненты, CSS, работа с DOM,
нативные API браузера), а также рефакторинг существующей панели администратора.

> **Статус:** подключено **2026-11-17**. Скилл `modern-web-guidance@1.0.1`
> (источник — `GoogleChrome/modern-web-guidance`) установлен в
> **`.agents/skills/modern-web-guidance`** (универсальная цель установщика: Cline,
> Codex, GitHub Copilot, Cursor и ещё 15 агентов). Манифест установки —
> **`skills-lock.json`** в корне репозитория (фиксирует источник, commit и хеш).
> Запись в Memory Bank — `activeContext.md` §0.0.61.

---

## 1. Зачем это правило

Модели по умолчанию воспроизводят **устаревшие** веб-паттерны (обучение на массиве
legacy-кода): самописные модалки на `div` + `z-index`, ручные обработчики «клика вне»,
`::-webkit-scrollbar`, JS-анимации вместо CSS, `IntersectionObserver` вместо scroll-driven
анимаций. Нативные API браузера решают это короче, доступнее и быстрее.

**Это правило обязывает СНАЧАЛА спросить у скилла, а потом писать код.**
Не «потом посмотрю», а до первой строки нового UI или рефакторинга.

---

## 2. Обязательный вызов перед написанием/рефакторингом UI

### 2.1. Порядок (4 шага, как в `SKILL.md`)

| # | Шаг | Действие |
|---|---|---|
| 1 | **Search** | Найти релевантные гайды по **англоязычному 2–5-словному** запросу об **одной** возможности/паттерне |
| 2 | **Retrieve** | Забрать гайд(ы) по `id` и **применить** описанные паттерны, оговорки и fallback'и |
| 3 | **Verify** | Сверить итоговый код с гайдом до завершения ответа (паттерн применён? fallback там, где нужен?) |
| 4 | **Disclose** | В конце ответа — секция `### Modern Web Guidance` (см. §2.4) |

```powershell
# 1. Поиск (одна capability на запрос; БЕЗ имён фреймворков и названий компонентов проекта)
npx.cmd -y modern-web-guidance@latest search "light dismiss dialog"

# 2. Получение гайда по id (несколько — через запятую)
npx.cmd -y modern-web-guidance@latest retrieve "dialog,html"
```

**Формулировка запроса (требование скилла, нарушение = слабые результаты):**
- Описывать **пользовательскую возможность** (`<глагол> + <UI/platform-объект>`), а не домен:
  `"confirmation modal dialog"` — да; `"подтверждение удаления устройства"` — нет;
- **Не** включать `React`, `Vite`, `Tailwind`, имена наших компонентов/роутов;
- **Одна** capability на запрос: `"responsive data table"`, а не `"table dark mode responsive"`;
- Не называть «намерение» вместо примитива: просьбу «подтверди перед удалением» переводить
  в `"confirm dialog"`.

### 2.2. Когда ОБЯЗАТЕЛЬНО, а когда НЕ нужно

**Обязательно** (сначала `search`, затем `retrieve`):

| Тема | Примеры запросов |
|---|---|
| Модалки/диалоги/popover | `"light dismiss dialog"`, `"declarative dialog control"` |
| Формы и валидация | `"validate input after interaction"`, `"native form validation"` |
| Таблицы, скролл, контейнерные запросы | `"responsive data table"`, `"container queries"` |
| Анимации и переходы | `"view transitions"`, `"scroll driven animation"` |
| Тёмная тема, скроллбары, иконки | `"dark mode color scheme"`, `"customize scrollbar"` |
| Доступность, focus, клавиатура | `"focus management dialog"`, `"accessible tabs"` |
| Даты/время/локали, санитизация HTML | `"format dates timezone"`, `"sanitize html"` |
| Производительность (CWV, изображения, шрифты) | `"optimize image loading"`, `"content-visibility"` |

**НЕ нужно** (не тратить время): backend (SQL/JPA), инфраструктура (Docker/CI/nginx),
тулчейн (Vite/tsconfig/ESLint), тесты, переименования, правка текстов, чисто типовые
изменения без UI-поведения.

### 2.3. Окружение: CLI требует **Node.js ≥ 22**

> **Проверено на этом контуре (2026-11-17):** системный Node — **v20.18.1**, а
> `modern-web-guidance` требует **≥ 22** (`engines: { node: ">=22.0.0" }`). На Node 20
> CLI **падает** до выполнения команды:
> `modern-web-guidance requires Node.js >= 22 (current: v20.18.1).`

**Варианты установки:**

```powershell
# Вариант A (рекомендуемый, постоянный): winget
winget install --id OpenJS.NodeJS.22

# Вариант B (без изменения системы): портативный распакованный Node 22
$N = 'C:\qmdm\temp\node22\node-v22.23.5-win-x64'   # temp/ в .gitignore
$env:PATH = "$N;$N\node_modules\npm\bin;" + $env:PATH
```

> **Выбран вариант A (2026-11-17):** Node 22.23.5 установлен **системно** через winget.
> Проверено: `node --version` → `v22.23.5`, `npx modern-web-guidance@latest legacy-scan`
> работает без портативного PATH. Совместимость подтверждена: Vite 7 (`^20.19.0 || >=22.12.0`),
> Docker (`node:20-alpine` — образ не зависит от хостового Node),
> CI (`.github/workflows/ci.yml` — `node-version: '20'`) не затронуты.
> **Важно:** уже запущенные процессы (в т.ч. терминалы IDE) сохраняют старый PATH —
> после установки нужно открыть новый терминал, иначе `node` останется v20.

**Флаги для скриптовых вызовов:** `-y` (без подтверждения),
`DISABLE_TELEMETRY=1` (отключить анонимную телеметрию Google — см. §5).

### 2.4. Шаг 4 обязателен: секция `### Modern Web Guidance` в ответе

Когда гайд **повлиял** на код — в конце ответа один пункт на применённый `id`
(1–2 предложения, от первого лица, с короткой **дословной** цитатой конкретного правила
или подводного камня). Если гайды запрашивались, но **ни один не применён** — одной
фразой назвать, что проверялось и почему не подошло. Выдумывать `id`/цитаты **запрещено**
(после сжатия контекста — перезапросить `search`/`retrieve`).

### 2.5. Где брать полные инструкции скилла

Первоисточник (читать при сомнениях, не дублируется здесь):
`.agents/skills/modern-web-guidance/SKILL.md`.
Каталог: `.agents/skills/modern-web-guidance/guides/**` (17 дисциплин, ~210 гайдов).

### 2.6. Сопутствующий скилл `frontend-design` (подключён 2026-12-06)

Установлен скилл **`frontend-design`** (`.agents/skills/frontend-design/SKILL.md`,
лицензия Apache‑2.0 в `LICENSE.txt`, запись в `skills-lock.json`, `sourceType: local`).
Назначение — помочь выбрать выразительное направление дизайна (типографика, цвет,
композиция, «атмосфера») при создании **нового** UI или переосмыслении существующего.

- **Когда обращаться:** задача на **создание/редизайн** интерфейса, поиск визуального
  направления, типографика/палитра — то есть выбор эстетики. «Как правильно сверстать /
  какой нативный API применить» — это `modern-web-guidance` (§2), не этот скилл.
- **Ограничение приоритета (обязательно):** скилл — **рекомендация по эстетике**, а не
  замена правилам проекта. Дизайн-система панели (`frontend/src/index.css`), существующие
  токены/компоненты и правила этого файла **первичны**. `frontend-design` не даёт права
  ломать консистентность панели, отключать проверки безопасности (`04-security-mdm.md`)
  или заменять принятые паттерны (нативные `<dialog>`, `Collapsible`, строгая типизация
  без `any`, соответствие TS ↔ Java DTO).
- Скилл не содержит кода проекта — это поведенческий гайд; сгенерированный по нему код
  обязан проходить `typecheck:all`/`eslint` и правила `00`/`06`.

---

## 3. Приоритет нативных веб-стандартов вместо JS-костылей

> **Правило:** если задача решается **штатной возможностью платформы** в целевых браузерах —
> использовать её, а не писать JS/подключать библиотеку. Написанный вручную код обязан
> нести реальную пользу, а не воспроизводить то, что браузер делает сам.

| Задача | ❌ Устаревший подход | ✅ Нативный стандарт |
|---|---|---|
| Модальное окно | `div` + `position:fixed` + `z-index:9999` + ручной overlay | **`<dialog>` + `showModal()`**: нативный focus-trap, `Esc`, top layer |
| Закрытие по клику вне | `document.addEventListener('mousedown')` + проверка `contains()` | **`closedby="any"`** / светлое закрытие, `::backdrop` |
| Тултип / меню / поповер | абсолютное позиционирование + JS-расчёт координат | **Popover API** (`popover`), **CSS Anchor Positioning** (`anchor-name`, `position-anchor`) |
| Сосуществующие оверлеи (диалог + меню внутри) | централизованный стек, ручное скрытие | **`moveBefore()`** — перемещение DOM без перемонтирования и потери состояния |
| Переключение видимости из кнопки | `onClick` → `setState` → рендер | **`command`/`commandfor`** — декларативно, без JS |
| Адаптивность **компонента** | media queries по вьюпорту | **`@container`** + `container-type` |
| Анимация появления/ухода | JS `setTimeout` + классы, библиотеки reveal-анимаций | **`@starting-style`** + `transition-behavior: allow-discrete`; **View Transitions** |
| Анимация при скролле | `scroll`-listener / `IntersectionObserver` + `aos`/`wowjs` | **CSS Scroll-Driven Animations** (`animation-timeline: view()`, `animation-range`) |
| Скроллбар | `::-webkit-scrollbar*` (только WebKit) | **`scrollbar-width`**, **`scrollbar-color`** (стандарт, кроссбраузерно) |
| Перекраска иконок | цепочка `filter: invert() sepia() saturate() hue-rotate()` | **CSS mask** (`mask: url(...)` + `background-color: currentColor`) или inline SVG `fill="currentColor"` |
| Валидация формы | свой JS-парсер; ошибка видна с загрузки | **`required`/`pattern`/`minlength`** + **`:user-valid`/`:user-invalid`** |
| Тёмная тема | отдельные наборы классов/условий в JS | **`color-scheme`** + `light-dark()` / `prefers-color-scheme` |
| Сортировка/поиск/копия массива | `[...arr].sort()`, `arr.reverse()`, цикл с конца | **`toSorted()`**, **`toReversed()`**, **`findLast()`**, **`findLastIndex()`** |
| Отправка по Enter | `onKeyDown` без проверки IME | проверять **`event.isComposing`** (иначе ломается ввод в CJK) |
| Санитизация HTML перед вставкой | `innerHTML` + сторонний санитайзер | **`setHTML()` / Sanitizer API** (где доступно); иначе — осознанный fallback |
| Загрузка тяжёлого блока | условный рендер + спиннер | **`content-visibility`**, `loading="lazy"`, **`fetchpriority`** |

**Ограничения приоритета (не догма):**
1. **Baseline.** Нативные API применяются свободно, если они **Baseline Widely available**.
   Для новых/нестабильных — следовать fallback'у из гайда (лёгкий, ≈≤50 строк, без тяжёлых
   polyfill), а не молча ломать старые браузеры.
2. **Экспериментальные** API (Origin Trial, volatile, single-engine) — **только с явного
   согласия владельца**: скилл намеренно блокирует их выдачу; разблокировка — командой
   `set-allow-origin-trials` / `set-allow-volatile-features` **интерактивно человеком**
   (агент выполнять не должен).
3. **Не переписывать ради переписывания.** Работающий и безопасный код — не трогать;
   править только то, что относится к задаче.

---

## 4. Строгая типизация React + TypeScript (согласно `00-project-rules.md`)

> Проект собирается с `"strict": true`, `noUnusedLocals`, `noUnusedParameters`,
> `erasableSyntaxOnly` (`frontend/tsconfig.app.json`). Проверка — `npm run typecheck:all`.

### 4.1. Жёсткие требования

1. **`any` запрещён** — в любом виде (`any`, `as any`, `<any>`, `any[]`,
   `Record<string, any>`). Для неизвестной формы — `unknown` + сужение, дженерик или
   точный тип. При неясной форме — **запросить уточнение**, а не «заглушить» `any`.
2. **Props — только через `interface`**, имя `<ComponentName>Props`:

   ```tsx
   interface RemoteSupportPanelProps {
     deviceId: string;
     apiLevel: number | null;
     canWrite: boolean;
   }

   export function RemoteSupportPanel({ deviceId, apiLevel, canWrite }: RemoteSupportPanelProps) {
     // …
   }
   ```
3. **Хуки типизируются явно**, если вывод неоднозначен:

   ```tsx
   const [artifact, setArtifact] = useState<DeviceArtifact | null>(null);
   const [items, setItems] = useState<DeviceFileEntry[]>([]);
   ```
4. **Рефы — типизированные и с `null`** (нативный элемент либо экземпляр API):

   ```tsx
   const dialogRef = useRef<HTMLDialogElement | null>(null);
   const anchorRef = useRef<HTMLButtonElement | null>(null);
   const mapRef = useRef<maplibregl.Map | null>(null);  // так уже сделано в components/map/
   ```
5. **Обработчики событий** — типы React (`React.ChangeEvent<HTMLInputElement>`,
   `React.MouseEvent<HTMLButtonElement>`, `React.KeyboardEvent<HTMLInputElement>`);
   не `(e: any)`.
6. **Перечисления — union-типы, а не `enum`**: `type AlertSeverity = 'INFO' | 'WARNING' | 'CRITICAL'`
   (и зеркалят Java enum из `03-api-contracts.md`).
7. **Доменные типы — из `frontend/src/types/index.ts`**, поля **дословно** совпадают с Java DTO
   (имя, регистр, `null`-ность). Не заводить локальный «похожий» тип.
8. **Функциональные компоненты** (без классов). Логику выносить в хуки/`utils`.

### 4.2. Как типизировать новые нативные атрибуты из современных гайдов

Свежие HTML-атрибуты могут отсутствовать в `@types/react@19`. **Разрешённый способ** —
изолированный точечный спред в месте применения, а не глобальный `any` и не правка типов в
`node_modules`:

```tsx
// Атрибуты (`command`/`commandfor`) новее, чем типы React: спред локален и объяснён.
<button
  {...({ commandfor: dialogId, command: 'show-modal' } as React.ButtonHTMLAttributes<HTMLButtonElement>)}
>
```

> Для DOM-операций, которые React не должен контролировать (`showModal()`, `close()`,
> `moveBefore()`), — вызывать через `ref` в `useEffect`, а не через состояние.
> `id`/`anchor-name` для нескольких экземпляров — генерировать через **`useId()`**.

---

### 4.3. Тёмная тема: серые токены уже инвертируются — `dark:*-gray-*` не добавлять

> **Найдено на устройстве просмотра (2026-12-03, дефект «названия панелей чёрные в тёмной теме»).**

Тема устроена так (`frontend/src/index.css`):

- вариант `dark:` включается **классом** на `<html>`: `@custom-variant dark (&:where(.dark, .dark *));`
  (`ThemeProvider` ставит `.dark`/`.light`);
- в `:root.dark` **токены серой шкалы инвертируются**: `--color-gray-50: #0b1220` … `--color-gray-800: #f1f5f9`,
  `--color-gray-900: #f8fafc`, плюс `--color-surface: #1e293b`.

**Следствие (обязательное правило):** класс `text-gray-800` / `bg-gray-50` / `border-gray-100`
**уже** меняет цвет вместе с темой — дописывать `dark:text-gray-100`, `dark:bg-gray-800`,
`dark:border-gray-700` **нельзя**: `dark:` идёт позже в каскаде и «переворачивает» инверсию
обратно (в тёмной теме текст становится почти чёрным, фон — светлым). Это и был дефект:
единственные в проекте `dark:*-gray-*` встречались в двух новых компонентах.

| Что нужно | Как писать |
|---|---|
| Текст/фон/границы из серой шкалы | **только** базовый токен: `text-gray-800`, `bg-gray-50`, `border-gray-100` |
| Акцентные цвета (indigo/amber/red/emerald/blue/green) | токены **не** инвертируются ⇒ добавлять dark-вариант: `bg-amber-50 dark:bg-amber-500/10`, `text-amber-800 dark:text-amber-300`, `text-indigo-600 dark:text-indigo-300` (как в существующих алертах/иконках) |
| «Поверхность» карточки | `bg-surface` (собственный токен: `#ffffff` / `#1e293b`) |

**Как проверять:** `dark:*-gray-*` не должен встречаться в исходниках (сейчас — 0 вхождений);
для новой панели — переключить тему тумблером и глазами убедиться, что текст читается.

> **Факт нарушения и исправления (2026-12-14).** Владелец сообщил, что на страницах «Профили» в тёмной
> теме текст не читается. Проверка подтвердила: в семи профильных файлах было **98** классов
> `dark:*-gray-*` (`pages/DeviceProfiles`, `pages/DeviceProfileForm`, `components/profiles/*`,
> `components/groups/GroupProfilesDialog`) — то есть правило ниже было нарушено при их написании.
> Все удалены регуляркой (`\s+dark:(…)?(bg|text|border|…)-gray-\d+`); в собранном CSS серых
> `dark:`-утилит теперь **0**, акцентные (`amber`/`indigo`) — **14** (им dark-вариант нужен).
> Проверка перед выкаткой: `typecheck:all`, `lint`, `build`, grep по `dist/**/*.css`.

---

## 5. Синхронизация типов и безопасность (обязательно к соблюдению)

Правила ниже **не отменяются** инструментом — инструмент подчинён им.

### 5.1. Синхронизация TS ↔ Java DTO (`03-api-contracts.md`)

1. Изменение API начинается **с реестра** (`.clinerules/03-api-contracts.md`), затем —
   Java DTO, затем — TS-тип в `frontend/src/types/index.ts`. **В одном изменении**, не «потом».
2. Имена полей, регистр, `null`-ность — **слово в слово**; Java `long` (epoch millis) → TS
   `number`; `LocalDateTime`/`OffsetDateTime` → TS `string` (ISO-8601); Java `enum` → union.
3. Если гайд предлагает изменить **форму данных** (например, отдавать `Date` вместо epoch
   millis) — это **изменение контракта**: сначала согласовать и обновить
   `03-api-contracts.md` + TS-типы + Java DTO, и только затем код.
4. Реактивное обновление UI после мутаций — через уже принятый механизм (React Query +
   SSE-инвалидация, §4.6 контрактов), а не «свой» поллинг.

### 5.2. Безопасность (`04-security-mdm.md` — наивысший приоритет)

1. **Данные от устройства недоверенные.** Логи/сообщения/имена файлов из телеметрии
   рендерятся как **текст** (React экранирует по умолчанию). `dangerouslySetInnerHTML`
   **запрещён** без явного согласования; нативный `setHTML()`/Sanitizer — **предпочтительнее**,
   но требует осознанного fallback и проверки политики.
2. **Секретов в клиенте нет.** В TS/бандл не попадают токены, ключи, shared-secret: JWT —
   только в рамках уже принятой схемы, HMAC-секрет — **никогда** в frontend (это контур
   устройства).
3. **Не расширять права в UI.** Скрытие кнопки — **не** защита: серверная проверка роли
   (`ROLE_ADMIN`/authority) обязательна. UI лишь **отражает** права (`canWrite`), не заменяет их.
4. **Опасные операции** (factory reset, wipe, reboot, lock, сброс пароля, удаление артефакта) —
   только явное подтверждение пользователем (для необратимых — ввод подтверждающего слова),
   как в `04-security-mdm.md` §3. Смена диалога на `<dialog>` **не отменяет** требование
   подтверждения — требования безопасности первичны, форма вторична.
5. **Ссылки/URL** из данных (файлы, отчёты, webhook) — только после проверки схемы
   (`http(s)`), без `javascript:`/`data:`.
6. **Ничего нового наружу**: гайды не дают повода ослаблять CORS, CSP или отключать проверки.

---

## 6. Алгоритм рефакторинга существующего фронтенда (`legacy-scan`)

> Применять, когда задача — **широкий** поиск устаревших паттернов по фронтенду
> («приведи UI к современным стандартам», «найди устаревшее», аудит). Для правки
> **конкретного** компонента/фичи `legacy-scan` **не запускать** — идти сразу в §2
> (`search` → `retrieve`).

### 6.1. Порядок (5 шагов)

```powershell
# 1. Скан (или --json для машинного разбора; --guide <id> — сузить до одного гайда)
npx.cmd -y modern-web-guidance@latest legacy-scan frontend/src
```

| # | Шаг | Как |
|---|---|---|
| 1 | **Скан** | `legacy-scan <path>` — найти устаревшие паттерны |
| 2 | **Верификация находок** | по рубрике `keepWhen`/`dropWhen`: отбросить ложные (fallback'и, кросс-файловые хелперы, vendor, похожие конструкции) |
| 3 | **Отчёт** | перечислить подтверждённые находки и план модернизации; указать, что `legacy-scan` покрывает **~20 %** каталога (только детерминированные правила) |
| 4 | **Модернизация** | `retrieve "<guide-id>"` → применить замену, **сохраняя** библиотеки как fallback там, где гайд требует |
| 5 | **Перепроверка** | повторный `legacy-scan` по изменённым файлам — подтвердить устранение |

**Запрещено:** «насиловать» скан ради нуля находок — править безопасный код, удалять
осознанные fallback'и или подстраиваться под статические правила. Отброшенные находки и
сохранённые fallback'и **остаются** в отчёте скан'а — это нормально, а не дефект.

### 6.2. Ошибки, которые НЕ считаем находками

- `[...arr]` от **не-массива** (`Set`, `Map`, `NodeList`) — это не «мелкая копия»;
- сортировка/фильтр внутри **утилитного хелпера**, где копия нужна по смыслу;
- vendor-код, сгенерированные файлы, тесты и примеры (сканируются только с
  `--include-docs-and-tests`);
- `filter` на **фотографиях/видео/аватарах** — не «перекраска иконки»;
- `::-webkit-scrollbar` в **vendor/legacy-совместимом** слое, если стандартные свойства
  уже заданы.

### 6.3. Фактические результаты сканов (2026-11-17, `frontend/src`)

**Первый прогон — 10 находок в 4 гайдах:**

```
Modern Web Guidance Analyzer — frontend/src
Found 10 modernization opportunities across 4 guides
(scanned 38 guides with deterministic rules; ~20% of the guidance corpus)
```

| Guide | Находок | Где | Решение |
|---|---|---|---|
| `customize-scrollbar-color-and-thickness` | 6 | `index.css:98,108,114`; `globals.css:29,39,45` | **устранено** (см. ниже) |
| `ime-safe-enter-submit` | 2 | `settings/AlertSettingsForm.tsx:226`; `pages/DeviceLogs.tsx:228` | **устранено** — реальный дефект |
| `icons` | 1 | `index.css:118` (`.login-logo`) | **открыто** — сознательно |
| `js` | 1 | `utils/track.ts:50` (`[...points].sort(...)`) | **открыто** — сознательно |

**Устранено в тот же день (мёртвый CSS):** `styles/globals.css` и `styles/theme.css`
**никем не импортировались** (`App.tsx`/`main.tsx` подключают только `index.css`) и удалены
вместе с `App.css` (шаблонный файл Vite, тоже без импорта). Перед удалением проверено:
`globals.css` тянул за собой `theme.css` (`@import`), а **единственный живой класс** оттуда —
`animate-pulse-slow`, используемый в `pages/Login.tsx:42–43`, — был перенесён в `index.css`
как утилита Tailwind 4 (`@theme { --animate-pulse-slow: … ; @keyframes pulse-slow { … } }`).
**Это была реальная поломка:** анимация «пятен» на экране входа не работала.

**Устранено в тот же день (P0/P1/P2/P5, §0.0.61-бис):**

| Что | Как |
|---|---|
| **P0** `ime-safe-enter-submit` (2) | `utils/keyboard.ts`: `onEnterSubmit` проверяет **`event.nativeEvent.isComposing`** (в `@types/react` у `KeyboardEvent` свойства нет — только deprecated `keyCode`) и вызывает `preventDefault()` перед `submit`. Применён в `AlertSettingsForm` (`onAdd`) и `DeviceLogs` (`applyFilters`) |
| **P1** диалоги (не находилось сканом) | Все **8** модалок → `<dialog>` + `showModal()`: `hooks/useModalDialog.ts`, CSS `dialog.modal-dialog` (+ `.is-card`), `::backdrop`, **`overscroll-behavior: contain`** (Шаг MANDATORY гайда) |
| **P2** `customize-scrollbar-color-and-thickness` (3) | Стандартные `scrollbar-color`/`scrollbar-width` (`:root` + `*`) + WebKit-псевдоэлементы **сохранены** как fallback под `@supports not (scrollbar-color: auto)` |
| **P5** | Убран дубль `import './index.css'` из `App.tsx` (подключён в `main.tsx`) |

**Перепроверка после правок — 2 находки (10 → 2):**

```
Found 2 modernization opportunities across 2 guides
* icons (1 finding)   → index.css (`.login-logo`)
* js (1 finding)      → utils/track.ts:50
```

Оба остатка **оставлены осознанно** и это не дефект:

- **`icons`** (`.login-logo`): цепочка `filter: invert() sepia() saturate() hue-rotate()`
  перекрашивает **растровый/векторный логотип под фирменный цвет**. Гайд сам исключает
  такие случаи (`dropWhen`: фильтр применяется «not to recolor an icon»). Перевод на
  CSS-mask здесь **ухудшил бы** результат: маска даёт одноцветную заливку, а логотипу нужен
  многоцветный фирменный вид с `drop-shadow`.
- **`js`** (`utils/track.ts:50`): `toSorted()` **сознательно не применён** — он Baseline с
  июля 2023 (Chrome 110 / Firefox 115 / Safari 16.4), а `build.target` проекта =
  **chrome107 / firefox104**, и `esbuild` синтаксис транспилирует, но методы **не
  полифилит**; `lib: ES2022` намеренно служит барьером (см. §6.3-бис ниже).

Ушли 3 находки из удалённого `globals.css`, 2 — `ime-safe-enter-submit`, 3 — скроллбар:
**ожидаемый результат**. Остальные находки скана «погашены» правкой, а не подгонкой под
статический анализатор.

> **Все модалки панели переведены на `<dialog>` — завершено 2026-12-05.** До правки ни одна
> из 8 модалок в `components/**` не имела `role="dialog"`/`aria-modal`, и в проекте было
> **ноль** обработчиков `Escape` при **21** самописном оверлее `fixed inset-0`.
>
> **Классификация (проверено по коду, не по памяти):**
>
> | Где | Что это | Статус |
> |---|---|---|
> | `components/**` (8 шт.) | модалки | ✅ **мигрированы** на `<dialog>` |
> | инлайн-модалки в `pages/**` (форма/привязка приложений + `VersionModal`, `PushMessages`, `DeviceLogs`, `DeviceDetail`, `Geofences`) и вынесенные `components/groups/*`, `components/users/*`, `ImportDevicesModal`, подтверждение в `components/DevicesTable.tsx` | модалки | ✅ **мигрированы** (последняя — `VersionModal`, 2026-12-05) |
> | `components/DevicesTable.tsx` (перехватчик закрытия меню), `layouts/MainLayout.tsx` (фон мобильного сайдбара), `pages/ConfigurationForm.tsx` (залипающий футер) | **не диалоги** | — корректно не трогать |
>
> `VersionModal` (`pages/Applications.tsx`) — последняя: `useModalDialog(…, true, true)` +
> `<dialog className="modal-dialog max-w-3xl w-full" closedby="any">`; **светлый откат сохранён**
> (прежний оверлей закрывался по `onClick={onClose}`). **Попутно найдена реальная JSX-ошибка**
> в attach-модалке того же файла: `<dialog>` закрывался `</div>` (незавершённая прошлая миграция)
> → `typecheck` падал (`TS17002`); исправлено. Разбор — `memory-bank/activeContext.md` §0.0.120.
>
> Мигрированные модалки — эталон: семантику, `Esc`, inert-фон, удержание и возврат
> фокуса предоставляет браузер (и поэтому `role`/`aria-modal`/focus-trap добавлять нельзя).

> **Дополнительно (совместимость рантайма) — проверено 2026-11-17.** Находка `js`
> (`toSorted()`) выявила важную вещь, которую нельзя пропустить: **`lib` в `tsconfig`
> и `build.target` в Vite — разные вещи и не связаны между собой.**
> - `lib: ["ES2022", …]` → **что разрешено *писать*** (набор `*.d.ts`, только typecheck).
>   Эксперимент: смена `lib` ES2022→ES2023 дала **байт-в-байт тот же бандл**
>   (`sha256 E5116175…` до и после) → на артефакт и рантайм **не влияет**.
> - `build.target` (в Vite 7 по умолчанию `'baseline-widely-available'` =
>   **chrome107, edge107, firefox104, safari16**) → ***для каких браузеров** код работает*.
> - `esbuild` транспилирует **синтаксис**, но **не полифилит встроенные методы**: проба с
>   `--target=chrome107` вернула `points.toSorted(...)` **без изменений**. А `toSorted()`
>   появился в Chrome 110 / Firefox 115 / Safari 16.4 (Baseline с июля 2023).
> - **`lib` полезен как БАРЬЕР — и это главный аргумент не поднимать его «на всякий случай».**
>   Проверено: при `lib: ES2022` компилятор **отклоняет** `toSorted()`
>   (`error TS2339: Property 'toSorted' does not exist`), при `lib: ES2023` — пропускает.
>   То есть текущий `lib` **согласован** с `build.target` (`chrome107/firefox104`) и не даёт
>   написать код, который упадёт у части парка. Поднять `lib` без подъёма `build.target` =
>   **снять защиту**, ничего не получив взамен.
> - **Правило:** прежде чем применять современный метод, проверять поддержку **у целевого
>   рантайма** (а не только то, что компилятор разрешил его написать), и помнить: полифиллов
>   (`core-js`, `@vitejs/plugin-legacy`) в проекте **нет**.
> - **Когда `lib` всё-таки повышать:** только вместе с `build.target` — то есть при осознанном
>   решении о минимальных поддерживаемых браузерах. Само по себе «обновить до свежего ES» —
>   не цель: в проекте **0** использований ES2023-методов (`toSorted`/`toReversed`/`findLast`
>   /`findLastIndex`), поэтому пользы нет, а барьер теряется.
>
> **Итог по P4 (2026-11-17):** `lib` и `build.target` **оставлены без изменений** —
> решение зафиксировано, правка не требуется.

---

## 6a. Нативные диалоги `<dialog>` — применённый стандарт (2026-11-17)

Все модальные окна панели переведены на `<dialog>` + `showModal()`. Это **обязательный**
паттерн для нового UI: самописные оверлеи (`div fixed inset-0` + `z-index` + ручной overlay)
**не добавлять**.

| Обязательно | Запрещено |
|---|---|
| `<dialog>` + `showModal()` | `show()` или атрибут `open` (модальное поведение теряется) |
| `aria-labelledby` на видимый заголовок (`id` из `useId()`) | `role="dialog"`, `aria-modal` — нативный диалог их уже даёт |
| `overscroll-behavior: contain` на `dialog:modal` и `::backdrop` | focus-trap, обработчик `Esc`, `inert` вручную |
| `::backdrop` для затемнения (`rgb(0 0 0 / 0.5)`) | `overflow: hidden` / `position: fixed` на `html`/`body` |
| `<form method="dialog">` или `command="close"` для закрытия | переопределение `display` у `dialog` вне `[open]` |
| `autoFocus` на **безопасном** действии в опасных подтверждениях | `closedby="any"` там, где подтверждение не должно отменяться кликом по фону |

**Инфраструктура в проекте:**

| Артефакт | Назначение |
|---|---|
| `frontend/src/hooks/useModalDialog.ts` | `showModal()` при монтировании + `close` → `onClose`; второй параметр `open` — для компонентов, которые всегда смонтированы (`DeviceInfoModal`) |
| `frontend/src/index.css` → `dialog.modal-dialog` | Геометрия + `::backdrop` + `overscroll-behavior`; модификатор `.is-card` — диалог сам рисует карточку (без вложенной прокрутки) |
| `frontend/src/utils/keyboard.ts` → `onEnterSubmit` | Enter-обработчики: проверка **`event.nativeEvent.isComposing`** (IME) + `preventDefault()` |

**Два варианта раскладки (осознанный выбор, не случайность):**

1. **`.is-card`** — диалог сам карточка (`background`/`border-radius`/`box-shadow`/`overflow: auto`).
   Короткие модалки: подтверждения, QR, формы пользователей. Оформление на `<dialog>`, потому
   что `overflow` обрезает тень **дочерних** элементов, а своя `box-shadow` — нет.
2. **Без модификатора** — диалог прозрачный контейнер, карточку рисует внутренний `div` со
   своей раскладкой (шапка / скролл-тело / подвал, `max-h-[90vh]`). Удобно длинным формам.

**Безопасность (`04-security-mdm.md` §3) первична:** смена механики диалога **не отменяет**
требование подтверждения опасных операций. Ширину диалога задаёт `dialog.modal-dialog`
(`width: min(100%, 100vw - 2rem)`), а предел — утилита `max-w-*` на самом `<dialog>`.



---

## 7. Чек-лист перед завершением задачи по фронтенду

- [ ] Для нового/изменённого UI выполнен `search` (+ `retrieve`), паттерны применены.
- [ ] В ответе есть секция **`### Modern Web Guidance`** (пункт на применённый `id`,
      либо фраза о том, что проверялось и не подошло).
- [ ] Нативные API предпочтены JS-костылям там, где это **Baseline**; для новых — fallback из гайда.
- [ ] Экспериментальные API (Origin Trial/volatile) **не** применены без согласия владельца.
- [ ] `npm run typecheck:all` — без ошибок; `npm run lint` — без ошибок.
- [ ] **`any` отсутствует**; Props — `interface`; рефы — `useRef<T | null>(null)`.
- [ ] TS-типы соответствуют Java DTO **слово в слово**; при изменении — обновлён
      `03-api-contracts.md` **в том же изменении**.
- [ ] Требования `04-security-mdm.md` не ослаблены (подтверждение опасных операций,
      отсутствие секретов в бандле, рендер недоверенных данных как текста).
- [ ] Диалог/форма сохранили доступность: фокус, `Esc`, подписи, клавиатурная навигация.
- [ ] (Для широкого рефакторинга) пройдены шаги §6.1, включая **повторный** `legacy-scan`.
- [ ] Обновлены `memory-bank/activeContext.md` и `progress.md`.

---

## 8. Эксплуатация инструмента

```powershell
# Обновление скилла (после выхода новой версии)
npx.cmd -y modern-web-guidance@latest update

# Список установленного (проверка, что Cline видит скилл)
npx.cmd -y skills list

# Удаление
npx.cmd -y modern-web-guidance@latest uninstall

# Переустановка начисто / выбор пакетов скиллов
npx.cmd -y modern-web-guidance@latest install --choose
```

**Что коммитить:** `.agents/skills/**` и `skills-lock.json` — **да**
(воспроизводимость у команды; секретов там нет — только гайды GoogleChrome,
Apache-2.0). Проверено: `.gitignore` их не исключает.



