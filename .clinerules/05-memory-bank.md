# 05 — Memory Bank: обязательный протокол для Cline

> **Источник:** официальная документация Cline —
> *Memory Bank* — https://docs.cline.bot/best-practices/memory-bank
>
> **Этот файл обязан выполняться в начале КАЖДОЙ задачи.** Правила из него имеют
> приоритет над привычкой «сразу писать код».

---

## 1. Что такое Memory Bank (официальная формулировка)

> «Memory Bank is a structured documentation system that helps Cline maintain context
> across sessions. Through structured markdown files, Cline can "remember" your project
> details across sessions.» — *Cline Docs, Memory Bank*

Смысл: **Memory Bank превращает Cline из stateless-ассистента в постоянного партнёра
по разработке.** Файлы — обычные markdown-файлы в проекте, доступные и мне, и вам.

### Состав (официальные «Core Files»)

| Файл | Назначение (по документации) |
|---|---|
| `memory-bank/projectbrief.md` | **Foundation document** — базовые требования и цели |
| `memory-bank/productContext.md` | Зачем проект существует, какие проблемы решает, UX-цели |
| `memory-bank/activeContext.md` | **Текущий фокус, последние изменения, следующие шаги** (обновляется чаще всего) |
| `memory-bank/systemPatterns.md` | Архитектура, паттерны проектирования, связи компонентов |
| `memory-bank/techContext.md` | Технологический стек, настройка, ограничения, зависимости |
| `memory-bank/progress.md` | Что работает, что осталось, известные проблемы |

Иерархия (из документации):

```
memory-bank/
├── projectbrief.md      # Foundation document
├── productContext.md    # Why this project exists
├── activeContext.md     # Current work focus
├── systemPatterns.md    # Architecture & patterns
├── techContext.md       # Tech stack & setup
└── progress.md          # Status & milestones
```

---

## 2. ОБЯЗАТЕЛЬНЫЙ ПРОТОКОЛ: чтение Memory Bank в начале каждой задачи

### 2.1. Правило (императив)

> **Я ОБЯЗАН прочитать ВСЕ файлы из `memory-bank/` перед началом работы над любой
> задачей** — до анализа кода, до правок, до запуска команд, до плана.

Порядок чтения (от фундамента к текущему состоянию):

1. `memory-bank/projectbrief.md` — что это за проект и его рамки
2. `memory-bank/productContext.md` — зачем проект, какие проблемы решает
3. `memory-bank/systemPatterns.md` — как устроена система
4. `memory-bank/techContext.md` — стек, команды, ограничения, безопасность
5. `memory-bank/activeContext.md` — **что делаем прямо сейчас**
6. `memory-bank/progress.md` — что сделано, что осталось, техдолг

### 2.2. Дополнительно (этот репозиторий)

Помимо Memory Bank я обязан учитывать все файлы `.clinerules/`:

- `01-android-client.md` — правила Android-кода
- `02-server-backend.md` — правила backend
- `03-api-contracts.md` — реестр контрактов API
- `04-security-mdm.md` — **правила безопасности (наивысший приоритет)**
- `05-memory-bank.md` — этот файл
- `06-frontend-modern-web.md` — фронтенд: Modern Web Guidance (Chrome),
  нативные веб-стандарты вместо JS-костылей, строгая типизация React, рефакторинг `legacy-scan`

**При конфликте:** `04-security-mdm.md` > остальные правила > удобство/скорость.

### 2.3. Что делать после чтения

1. **Проверить соответствие:** задача не должна противоречить `projectbrief.md` и правилам.
2. **Опираться на `systemPatterns.md`:** следовать существующим паттернам, не изобретать свои.
3. **Использовать команды из `techContext.md`** (актуальные для Windows/PowerShell).
4. **Учесть `activeContext.md`:** не дублировать сделанное, продолжить с нужного места.
5. **Свериться с `progress.md`:** известен ли уже этот баг, есть ли обходной путь.
6. Требуется изменение архитектуры — **предложить обновление документов**.

---

## 3. Ключевые команды (официальные)

| Команда | Что делает |
|---|---|
| **«follow your custom instructions»** | Прочитать Memory Bank и продолжить с того места, где остановились |
| **«initialize memory bank»** | Создать начальную структуру для нового проекта |
| **«update memory bank»** | Запустить полный пересмотр и обновление документации |

Работают вместе со встроенными слэш-командами; `/newtask` и `/smol` помогают управлять
контекстным окном, не теряя прогресс.

---

## 4. Управление контекстным окном (официальная механика)

> «Every AI model has a context window that limits how much information it can process
> at once. As you work, this window fills with conversation history, file contents, and
> tool results. Memory Bank helps you preserve important knowledge when you need to free
> up space.»

**Manual approach** (по документации) — когда окно заполняется:

1. Попросить Cline сделать **«update memory bank»** — зафиксировать текущее состояние.
2. Начать новую беседу.
3. Попросить **«follow your custom instructions»** — продолжить без потери контекста.

---

## 5. Когда я ОБЯЗАН обновлять Memory Bank

Обновление выполняется **немедленно**, без отдельного напоминания, когда:

| Триггер | Что обновлять |
|---|---|
| Найден и устранён баг | `activeContext.md` (фокус, итог), `progress.md` (если системная проблема) |
| Реализована новая функциональность | `progress.md` (§ работает), `activeContext.md` |
| Изменилась архитектура / паттерн | `systemPatterns.md`, при необходимости `techContext.md` |
| **Спроектирована новая фича / составлена спецификация** | `memory-bank/plan-<slug>.md` (скилл `tech-spec-writer`); решение с альтернативами — `adr-<NNN>-<slug>.md` |
| Изменён API-контракт | `.clinerules/03-api-contracts.md` **и** связанные DTO/TS-типы |
| Изменён стек / команды сборки / окружение | `techContext.md` |
| Изменены требования / рамки | `projectbrief.md`, `productContext.md` |
| Обнаружен техдолг или риск безопасности | `progress.md` (§ техдолг), `04-security-mdm.md` (при необходимости) |
| Сменилась текущая задача | `activeContext.md` (обязательно) |
| Пользователь просит «update memory bank» | Все файлы, требующие актуализации |

**Правило:** `activeContext.md` — самый «живой» файл (что происходит сейчас);
`progress.md` — общая картина и техдолг.

---

## 6. Best Practices (официальные, из документации Cline)

> — Start with a basic project brief and let structure evolve
> — Let Cline help create the initial structure
> — `activeContext.md` changes most frequently; update it after each session
> — `progress.md` tracks milestones; review it when resuming work
> — Update after significant milestones or direction changes
> — Use Cline Rules to store the Memory Bank instructions per project

По-русски:

1. Начинать с базового project brief, позволять структуре развиваться.
2. Давать Cline помогать создавать начальную структуру.
3. `activeContext.md` меняется чаще всего — обновлять после каждой сессии.
4. `progress.md` отслеживает вехи — просматривать при возобновлении работы.
5. Обновлять после значимых вех или смены направления.
6. Хранить инструкции Memory Bank в файле правил проекта — **что и сделано этим файлом**.

---

## 7. Мой рабочий цикл (обязательный, для этого проекта)

```
┌─ НАЧАЛО ЗАДАЧИ ────────────────────────────────────────────────┐
│ 1. Прочитать ВСЕ файлы memory-bank/ (см. §2.1)                 │
│ 2. Прочитать .clinerules/ (особенно 04-security-mdm.md)        │
│ 3. Убедиться, что задача согласуется с projectbrief.md         │
│ 4. Свериться с activeContext.md — не дублирую ли работу        │
│ 5. Проверить progress.md — известен ли уже этот баг            │
└────────────────────────────────────────────────────────────────┘
                              ↓
┌─ ВЫПОЛНЕНИЕ ───────────────────────────────────────────────────┐
│ 6. Следовать паттернам из systemPatterns.md                    │
│ 7. Использовать команды из techContext.md (Windows/PowerShell) │
│ 8. Соблюдать правила 01 / 02 / 03 / 04                         │
│ 9. Валидировать результат (сборка / тесты / запуск)            │
└────────────────────────────────────────────────────────────────┘
                              ↓
┌─ ЗАВЕРШЕНИЕ ───────────────────────────────────────────────────┐
│ 10. Обновить activeContext.md (что сделано, что дальше)        │
│ 11. Обновить progress.md (статус, техдолг, roadmap)            │
│ 12. Затронуты API/архитектура/стек — обновить соответствующие  │
│     документы                                                  │
│ 13. Отчитаться пользователю: что сделано, что проверено        │
│     (со ссылкой на обновлённые файлы Memory Bank)              │
└────────────────────────────────────────────────────────────────┘
```

---

## 8. Напоминание самому себе

- **Не начинать работу, не прочитав Memory Bank.** Даже если задача кажется «мелкой».
- **Не полагаться на память между сессиями.** Память сбрасывается — источник истины
  только файлы `memory-bank/`.
- **Не противоречить `04-security-mdm.md`.** При сомнении — спросить пользователя.
- **Не оставлять документы устаревшими.** Обновлённый Memory Bank — часть выполненной задачи.
- **Если документа нет или он пуст** — создать/заполнить его, а не работать «на память».

---

## 9. Ссылки

- Cline Docs — Memory Bank: https://docs.cline.bot/best-practices/memory-bank
- Cline Docs — Rules (`.clinerules`): https://docs.cline.bot/features/cline-rules
- Индекс документации Cline: https://docs.cline.bot/llms.txt
