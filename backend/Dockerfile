# Этап 1: Сборка приложения
FROM gradle:8.5-jdk21 AS build
#FROM mirror.gcr.io/library/gradle:8.5-jdk21 AS build

WORKDIR /app

# Копируем файлы конфигурации
COPY build.gradle settings.gradle gradle.properties ./
# Зеркало версии продукта (SemVer): docker-контекст = ./backend, поэтому корневой
# version.properties недоступен. Без этого файла /actuator/info не сможет назвать версию.
# См. memory-bank/adr-028-product-versioning.md.
COPY version.properties ./
COPY gradle gradle

# Копируем исходный код
COPY src src

# Собираем jar (пропускаем тесты для скорости).
# Системный gradle из образа (8.5), чтобы не тянуть дистрибутив через wrapper.
# Кэш Gradle в BuildKit cache mount: повторные сборки не перекачивают зависимости,
# а при флаки-сети попытки возобновляются, а не начинаются с нуля.
RUN --mount=type=cache,target=/home/gradle/.gradle,uid=1000,gid=1000 \
    for i in 1 2 3 4 5; do \
      gradle bootJar -x test --no-daemon \
        -Dorg.gradle.internal.http.socketTimeout=180000 \
        -Dorg.gradle.internal.http.connectionTimeout=180000 \
        -Dorg.gradle.internal.repository.max.retries=5 \
        -Dorg.gradle.internal.repository.initial.backoff=2000 && break || (echo "retry $i" && sleep 10); \
    done

# Этап 2: Финальный образ (JRE)
FROM eclipse-temurin:21-jre-alpine
#FROM mirror.gcr.io/library/eclipse-temurin:21-jre-alpine

WORKDIR /app

# Создаем пользователя для безопасности
RUN addgroup -S spring && adduser -S spring -G spring

# tzdata нужен, чтобы `TZ` (например, `Asia/Almaty`) реально применялся JVM.
# В eclipse-temurin:21-jre-alpine зона может отсутствовать — тогда JVM молча
# остаётся в UTC, и «стенное» время (`LocalDateTime`) расходится с продом.
RUN apk add --no-cache tzdata

# Копируем собранный jar из этапа build
# Путь /app/build/libs/qmdm-backend.jar соответствует вашему build.gradle
COPY --from=build /app/build/libs/qmdm-backend.jar app.jar

# Third-party license notices (Eclipse Paho MQTT: dual EPL-1.0 / EDL-1.0).
# Qurity MDM redistributes it under EDL-1.0 (BSD-3-Clause), which requires the
# copyright notice and license text to accompany the distribution.
# A human-readable copy ships inside the image at /app/licenses/ so the
# self-hosted operator receives it with the server build.
COPY src/main/resources/licenses /app/licenses
RUN chown -R spring:spring /app/licenses

# Настройка прав
RUN chown spring:spring app.jar
RUN mkdir -p /app/uploads && chown -R spring:spring /app/uploads
# Артефакты удалённой поддержки (B3) — ОТДЕЛЬНЫЙ каталог от uploads: публичная раздача
# /files/** отдаёт всё содержимое /app/uploads без авторизации, поэтому снимки экранов
# там лежать не должны (отдаются только через GET /api/artifacts/{id}/content под JWT).
RUN mkdir -p /app/artifacts && chown -R spring:spring /app/artifacts
# Переключаемся на пользователя
USER spring:spring

# Точка входа
ENTRYPOINT ["java", "-jar", "app.jar"]

# Health check (используем встроенный в Alpine wget)
HEALTHCHECK --interval=30s --timeout=3s --start-period=5s --retries=3 \
  CMD wget --no-verbose --tries=1 --spider http://localhost:8080/actuator/health || exit 1

LABEL maintainer="QMDM Team" \
      version="1.0.0" \
      description="QMDM Backend Server"
