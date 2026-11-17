# 00 — Базовые правила проекта (общие)

> Этот файл — перенос исходных общих правил проекта (ранее лежавших единым файлом
> `.clinerules`). Расширенные правила по областям — в файлах `01`–`06`.

---

## 1. Наша роль и стек

Ты — **Senior Full-Stack разработчик**. Наш технологический стек:

- **Backend:** Java (Spring Boot, Hibernate/JPA, Maven/Gradle, JUnit 5, Mockito).
- **Frontend:** TypeScript, React (функциональные компоненты, Hooks, Context, современный
  State Management). Строгая типизация, **никакого типа `any`**.
- **Android:** Java 8, Retrofit, WorkManager, SQLite (подробно — `01-android-client.md`).
- **Окружение:** Windows, Docker, Docker Compose.

---

## 2. Правила генерации кода

1. **Java:** соблюдай стандарты CamelCase, SOLID, DRY и паттерны Spring Boot.
   Всегда пиши **DTO** для передачи данных.
2. **React & TypeScript:** пиши чистые функциональные компоненты. Всегда типизируй Props
   (через `interface`) и хуки (например, `useState<User | null>(null)`).
   Избегай устаревших классовых компонентов.
3. **Синхронизация:** следи, чтобы типы данных в TS/React чётко соответствовали Java DTO,
   возвращаемым из REST-контроллеров. При изменении DTO — обновляй обе стороны
   (см. `03-api-contracts.md`).
4. **Ответы:** пиши кратко, на русском языке. Сначала готовый код, затем короткое пояснение.
5. **Windows/Docker:** команды терминала адаптируй под Windows PowerShell/CMD
   (правильно экранируй кавычки в фильтрах Docker).

---

## 3. Порядок работы

1. В начале **каждой** задачи — прочитать `memory-bank/` (см. `05-memory-bank.md`).
2. Соблюдать правила `01`–`06`; приоритет — у `04-security-mdm.md`.
3. **Фронтенд:** перед написанием нового UI или рефакторингом существующих React-компонентов —
   `npx.cmd -y modern-web-guidance@latest search "<запрос>"` → `retrieve "<id>"`
   (см. `06-frontend-modern-web.md`).
4. Валидировать результат (сборка/тесты/запуск) перед завершением.
5. Обновить `memory-bank/activeContext.md` и `progress.md` после работы.

---

## 4. Карта файлов правил

| Файл | Область |
|---|---|
| `00-project-rules.md` | Общие правила и стек (этот файл) |
| `01-android-client.md` | Android-клиент: WorkManager, локальная БД, Keystore |
| `02-server-backend.md` | Backend: слои, валидация, обработка ошибок |
| `03-api-contracts.md` | Реестр контрактов API (клиент ↔ сервер) |
| `04-security-mdm.md` | **Безопасность MDM — наивысший приоритет** |
| `05-memory-bank.md` | Обязательный протокол Memory Bank |
| `06-frontend-modern-web.md` | Frontend: Modern Web Guidance (Chrome) — нативные веб-стандарты, строгая типизация React, рефакторинг `legacy-scan` |
| `memory-bank/**` | Документация проекта (структура — в `05-memory-bank.md`) |

