# Project Brief — QMDM (Qurity / Quantum Mobile Device Management)

> Фундаментальный документ. Задаёт цели и рамки проекта. Читается первым.
> Источник истины для: области работ, стеков, состава репозитория.

## 1. Что это

**QMDM** — клиент-серверная MDM-система (Mobile Device Management) для управления парком
Android-устройств: корпоративных телефонов, планшетов, ТВ-приставок и киосков.

Клиент — Android-приложение-лаунчер (`kz.qurity.mdm.launcher`), приводимое в режим
**Device Owner** (Android Enterprise) и превращающее устройство в управляемый киоск.
Сервер — веб-панель администратора + REST API + MQTT-брокер для push-команд.

Проект — форк/реимплементация экосистемы **Headwind MDM**: Android-клиент происходит от
`hmdm-android`, серверная сторона совместима с публичным REST-контрактом HMDM-клиентов
(эндпоинты `/rest/public/sync/...`, `/rest/plugins/...`).

## 2. Цели

| # | Цель | Критерий достижения |
|---|------|---------------------|
| 1 | Централизованное управление конфигурациями устройств | Админ задаёт конфигурацию в панели, устройство получает её автоматически |
| 2 | Kiosk / single-purpose режим | Устройство показывает только разрешённые приложения, блокирует настройки и выход |
| 3 | Удалённое управление (команды) | Reboot, factory reset, lock, сброс пароля, push-сообщения доставляются на устройство |
| 4 | Инвентаризация и телеметрия | Сервер хранит device info, detailed info, логи устройства и геолокацию (`device_locations`) |
| 5 | Развёртывание без ручных действий | QR-код Android Enterprise provisioning для enrollment |

## 3. Рамки (scope)

### Входит в проект

- **Android-клиент** (`qurity-mdm-android/`) — приложение-лаунчер + библиотека `lib` для сторонних приложений.
- **Backend** (`backend/`) — Spring Boot REST API, бизнес-логика, работа с БД, MQTT-публикация команд, JWT/auth.
- **Frontend** (`frontend/`) — React/TypeScript SPA веб-панели администратора.
- **Инфраструктура** — `docker-compose.yml` (PostgreSQL, Redis, RabbitMQ, Mosquitto, backend, frontend/nginx), `ssl/`, `mosquitto/`.

### НЕ входит (на текущий момент)

- iOS / Windows / Linux клиенты.
- Multi-tenant SaaS-режим (проект разворачивается как single-server).
- Собственный FCM/Google-сервис push — используется MQTT и короткий polling.
- Синхронизация с внешними каталогами (LDAP/AD) — не реализовано.
- Мобильное приложение администратора.

## 4. Ключевые персонажи

- **Администратор MDM** — работает в веб-панели: создаёт конфигурации, управляет устройствами и группами, отправляет команды, читает логи.
- **Оператор** — ограниченные права (безопасность/конфигурации только для чтения, часть команд).
- **Viewer** — только просмотр.
- **Устройство (Android-клиент)** — недоверенный участник: все его данные валидируются на сервере.

## 5. Структура репозитория

```
c:\qmdm\
├── backend/               # Spring Boot 3 (Java 21) — REST API, бизнес-логика
│   ├── src/main/java/com/qmdm/
│   │   ├── controller/    # REST-эндпоинты (incl. hmdm/HmdmPublicApiController — совместимость с Android-клиентом)
│   │   ├── service/       # бизнес-логика (DeviceService, ConfigurationService, PushService, ...)
│   │   ├── model/         # JPA-сущности (Device, Configuration, Command, LoggingRule, ...)
│   │   ├── repository/    # Spring Data JPA репозитории
│   │   ├── mapper/        # MapStruct-мапперы Entity → DTO (DeviceMapper, GroupMapper, …)
│   │   ├── dto/           # DTO: api-контракты + dto/hmdm (контракты Android-клиента)
│   │   ├── security/      # JWT, HMAC-подпись, SecurityConfig
│   │   ├── mqtt/          # публикация команд в MQTT
│   │   └── job/           # плановые задачи (очистка detailed info)
│   └── src/main/resources/db/migration/   # Flyway V1..V20
├── frontend/              # React 19 + TypeScript + Vite + TanStack Query + Tailwind
│   └── src/{pages,components,api,contexts,types}/
├── qurity-mdm-android/    # Android-клиент (Qurity MDM launcher)
│   ├── app/               # приложение-лаунчер (kz.qurity.mdm.launcher)
│   └── lib/               # AAR-библиотека MDM API для сторонних приложений
├── mosquitto/             # конфигурация MQTT-брокера
├── ssl/                   # сертификаты (НЕ читать/не логировать!)
├── logs/                  # логи контейнеров
├── docker-compose.yml     # оркестрация всего стека
├── memory-bank/           # ← этот Memory Bank
└── .clinerules/           # правила для Cline
```

## 6. Статус и зрелость

- Проект в активной разработке (стадия «рабочий прототип на боевом контуре»).
- Боевой сервер: `https://qmdm.qrity.kz` (nginx → backend:8080, wildcard-сертификат `*.qrity.kz`).
- Реализованы: enrollment, конфигурации, приложения/версии, файлы, группы, команды (push+MQTT),
  приём логов устройства, detailed info, QR-provisioning, JWT-auth и роли.
  Геолокация: клиентская выгрузка и серверное хранение реализованы (V22, 2026-11-14).
- Известные ограничения см. в `progress.md` и `activeContext.md`.

## 7. Связанные документы

- `productContext.md` — зачем продукт и какие проблемы решает.
- `systemPatterns.md` — архитектура и взаимодействие клиента и сервера.
- `techContext.md` — стек, сборка, запуск, безопасность.
- `activeContext.md` — текущий фокус работ.
- `progress.md` — что сделано и что осталось.
