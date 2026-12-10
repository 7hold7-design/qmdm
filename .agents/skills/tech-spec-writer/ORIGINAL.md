---
name: tech-spec-writer
description: Генерация детальной технической документации, архитектурных спецификаций (RFC/Tech Spec) и контрактов API для Full-Stack и Mobile систем (Java 21/Spring Boot, PostgreSQL, React/TS, Android java).
---

# Skill: Technical Specification & Architecture Writer

## Цель
Создать исчерпывающую, однозначную и готовую к передаче в разработку техническую спецификацию (Tech Spec) по описанию фичи или модуля. Спецификация должна связывать все слои системы (PostgreSQL -> Java Backend -> React Frontend / Android Client) едиными контрактами без расхождений в типах данных.

## Пошаговый алгоритм работы

### Шаг 1: Анализ и уточнение (если данных недостаточно)
Перед генерацией документа проверь входные данные на критические пробелы:
- Понятны ли бизнес-цель и акторы (роли пользователей)?
- Определены ли сценарии оффлайн-работы / фоновой синхронизации (критично для Android WorkManager + SQLite)?
- Известны ли нефункциональные требования (нагрузка, идемпотентность, права доступа)?
*Если входных данных катастрофически мало — задай 3–5 точечных вопросов. Если контекста достаточно (или пользователь просит сделать по best practices) — зафиксируй разумные допущения в разделе «Assumptions» и переходи к генерации.*

### Шаг 2: Генерация спецификации по строгому шаблону
Сформируй документ в формате Markdown со следующей структурой:

---

#### 1. Overview & Goals (Обзор и цели)
- **Контекст и цель:** Зачем реализуется фича (1–2 абзаца).
- **Scope (Входит в рамки):** Конкретный список реализуемого функционала.
- **Out of Scope (Не входит в рамки):** Что сознательно отложено на следующие итерации.
- **Assumptions (Допущения):** Принятые технические допущения.

#### 2. System Architecture & Data Flow (Архитектура и потоки данных)
- Текстовое описание взаимодействия компонентов.
- **Sequence Diagram (Mermaid):** Диаграмма последовательности (`sequenceDiagram`) для основного (Happy Path) и критического ошибочного сценария, отражающая взаимодействие: `Client (Web / Android)` -> `Spring Boot API` -> `PostgreSQL` (и `WorkManager / Local SQLite` при наличии оффлайн-логики).

#### 3. Database Design (PostgreSQL & Mobile SQLite)
- **PostgreSQL (Backend):**
  - ER-диаграмма (`erDiagram` в Mermaid) при наличии 2+ таблиц.
  - Готовый **SQL DDL** (совместимый с Flyway/Liquibase): типы данных PostgreSQL (`BIGINT GENERATED ALWAYS AS IDENTITY` или `UUID`, `TIMESTAMPTZ`, `JSONB`), ограничения (`NOT NULL`, `UNIQUE`, `FOREIGN KEY`), индексы под конкретные запросы.
- **SQLite (Android Local Storage — если затрагивается мобильный клиент):**
  - Структура локальных таблиц, поля статуса синхронизации (`sync_status`, `updated_at`), стратегия разрешения конфликтов (например, Last-Write-Wins или Server-Wins).

#### 4. API Contracts (Единые контракты)
Для каждого эндпоинта укажи:
- **Method & Path:** например, `POST /api/v1/orders`
- **Auth & Permissions:** требуемая роль / токен.
- **Request / Response JSON-примеры.**
- **Строгие модели данных (синхронизированные по полям и типам):**
  - **Backend (Java 21):** `public record ...` с аннотациями Jakarta Validation (`@NotNull`, `@Size` и др.).
  - **Frontend (TypeScript):** `export interface ...` (строгая типизация, без `any`).
  - **Android (java):** `data class ...` (с учетом nullability `?`).
- **Коды ошибок (RFC 7807 `ProblemDetail`):** Таблица возможных HTTP-статусов (`400`, `401`, `403`, `404`, `409`, `422`) и бизнес-кодов ошибок.

#### 5. Client-Side Specifications (Frontend & Android)
- **Web (React / TypeScript / Vite):**
  - Управление состоянием (кэширование, инвалидация ключей в TanStack Query / стор).
  - Состояния UI: `Loading` (скелетоны), `Empty`, `Error`, `Success`.
- **Mobile (Android java):**
  - Логика работы в оффлайне и фоновая синхронизация через `WorkManager` (`CoroutineWorker`, `Constraints`, `BackoffPolicy`).

#### 6. Non-Functional Requirements & Edge Cases (НФТ и граничные случаи)
- **Безопасность:** защита от IDOR, SQL-инъекций, валидация входных данных.
- **Производительность:** пагинация (cursor или offset), защита от N+1 запросов в JPA.
- **Идемпотентность и конкурентность:** поведение при двойном клике или параллельных запросах (например, `Idempotency-Key` или оптимистичная блокировка `@Version`).
- **Тестирование (Test Plan):** чек-лист ключевых Unit-тестов (JUnit 5 + Mockito) и интеграционных тестов (Testcontainers PostgreSQL).

---

## Правила оформления
- Пиши четко, техническим языком, без маркетинговых оборотов.
- Все диаграммы оформляй исключительно в синтаксисе **Mermaid** (` ```mermaid `).
- Проверяй консистентность: если поле `createdAt` в JSON передается в формате ISO-8601 UTC, оно должно быть `TIMESTAMPTZ` в PostgreSQL, `Instant`/`OffsetDateTime` в Java 21, `string` в TypeScript и `String` (или `Instant`) в java.
