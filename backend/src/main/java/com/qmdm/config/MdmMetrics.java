package com.qmdm.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Бизнес-метрики QMDM для Grafana (G7).
 *
 * <p><b>Зачем отдельный бин.</b> Micrometer из коробки даёт только «технические» метрики
 * (JVM, HTTP, пул БД). Дашборд про <b>парк устройств</b> без счётчиков enrollment/команд/
 * телеметрии будет пустым по смыслу, поэтому бизнес-события считаются здесь.
 *
 * <p><b>Кардинальность.</b> Метки — только <b>низкокардинальные</b> (тип команды, статус,
 * вид артефакта). Идентификаторы устройств/приложений в метки <b>не попадают</b>: иначе число
 * временных рядов растёт вместе с парком и Prometheus «пухнет».
 *
 * <p><b>Секретов нет</b> — считаются только факты ({@code 04-security-mdm.md} §7).
 *
 * <p>Счётчики создаются при первом обращении ({@code counter(...)} идемпотентно возвращает
 * существующий) — предварительная регистрация не нужна.
 */
@Slf4j
@Component
public class MdmMetrics {

    private final MeterRegistry registry;

    public MdmMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    // ================= Enrollment / устройства =================

    /** Успешный enrollment (выдача конфигурации известному устройству). */
    public void enrollment() {
        registry.counter("qmdm.enrollments").increment();
    }

    // ================= Команды =================

    /** Команда отправлена устройству (по типу). */
    public void commandSent(String type) {
        registry.counter("qmdm.commands.sent", "type", safe(type)).increment();
    }

    /** Команда сменила статус (PENDING/SENT/COMPLETED/FAILED/...). */
    public void commandStatus(String status) {
        registry.counter("qmdm.commands.status", "status", safe(status)).increment();
    }

    // ================= Push =================

    /** Push-сообщение отправлено (по типу сообщения). */
    public void pushSent(String messageType) {
        registry.counter("qmdm.push.sent", "messageType", safe(messageType)).increment();
    }

    // ================= Телеметрия =================

    /** Принято удалённых логов (штук за вызов). */
    public void logsIngested(int count) {
        if (count > 0) registry.counter("qmdm.telemetry.logs").increment(count);
    }

    /** Принято точек геолокации (штук за вызов). */
    public void locationsIngested(int count) {
        if (count > 0) registry.counter("qmdm.telemetry.locations").increment(count);
    }

    /** Принято снимков подробной информации (штук за вызов). */
    public void detailedInfoIngested(int count) {
        if (count > 0) registry.counter("qmdm.telemetry.detailed.info").increment(count);
    }

    // ================= Артефакты (B3) =================

    /** Заявка на артефакт (вид: SCREENSHOT/PULLED_FILE). */
    public void artifactDeclared(String kind) {
        registry.counter("qmdm.artifacts.declared", "kind", safe(kind)).increment();
    }

    /** Артефакт получен/провален (статус: READY/FAILED). */
    public void artifactStatus(String status) {
        registry.counter("qmdm.artifacts.status", "status", safe(status)).increment();
    }

    // ================= Удалённое управление (G10) =================

    /** Сессия удалённого управления запрошена. */
    public void remoteSessionRequested() {
        registry.counter("qmdm.remote.sessions.requested").increment();
    }

    /** Сессия закрыта (по причине STOP/TTL/ERROR/...). */
    public void remoteSessionClosed(String reason) {
        registry.counter("qmdm.remote.sessions.closed", "reason", safe(reason)).increment();
    }

    // ================= Привязка трека к дорогам (map matching) =================

    /**
     * Запрос привязки трека к дорогам.
     *
     * <p>Движок — внешний процесс (OSRM), поэтому важен не только факт запроса, но и
     * его исход: рост {@code result=raw} означает, что привязка не работает (выключена,
     * недоступна, дорога не найдена <b>или на дороги легла меньшая часть точек</b>
     * ({@link com.qmdm.service.LocationService#MIN_MATCHED_FRACTION}) — это деградация
     * представления, а не сбой данных.
     */
    public void mapMatching(boolean success) {
        registry.counter("qmdm.mapmatching.requests", "result", success ? "snapped" : "raw").increment();
    }

    /** Метка-safe: {@code null}/пусто → {@code unknown} (Prometheus не любит пустые значения). */
    private static String safe(String value) {
        return (value == null || value.isBlank()) ? "unknown" : value;
    }
}
