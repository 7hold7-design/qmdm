package com.qmdm.job;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Gauge-метрики для Grafana (G7): состояние парка и объём телеметрии.
 *
 * <p><b>Почему джоб, а не счётчики.</b> Счётчики ({@code MdmMetrics}) считают события
 * «по факту». Но состояние — это <b>значение</b> (сколько устройств online, сколько байт в
 * таблицах), его нельзя накопить: нужен периодический замер. Gauge обновляется раз в минуту.
 *
 * <p><b>Зачем размеры таблиц.</b> Это единственная метрика, по которой видно <b>работу</b>
 * ретеншена (2026-11-23): рост и ночное падение размера `device_log`/`device_locations`/
 * `audit_log`/`push_history`/`device_detailed_info`. Без неё «ротация включена, но не работает»
 * осталось бы незамеченным до заполнения диска.
 *
 * <p><b>Реализация gauge.</b> Micrometer gauge «подтягивает» значение из объекта-держателя
 * при каждом опросе, поэтому держатели ({@link AtomicLong}) кэшируются по имени+меткам —
 * обновляем только их значение, а не пере-регистрируем метр.
 *
 * <p>Секретов нет; идентификаторы устройств в метки <b>не попадают</b> (кардинальность).
 */
@Slf4j
@Component
public class MetricsGaugeJob {

    /** Порог «онлайн» (минуты) — согласован с панелью (`utils/deviceStatus.ts`). */
    private static final int ONLINE_THRESHOLD_MINUTES = 5;

    /** Таблицы телеметрии, размер которых показывает работу ретеншена. */
    private static final List<String> TELEMETRY_TABLES = List.of(
            "device_log", "device_locations", "device_detailed_info", "audit_log", "push_history");

    private final MeterRegistry registry;

    /** Лицензия: gauge «использовано/лимит/осталось дней» — по ним видно работу лицензирования. */
    private final com.qmdm.license.LicenseService licenseService;

    /** Держатели значений gauge: ключ «имя|метки» → атомарное значение. */
    private final ConcurrentHashMap<String, AtomicLong> holders = new ConcurrentHashMap<>();

    @PersistenceContext
    private EntityManager entityManager;

    public MetricsGaugeJob(MeterRegistry registry, com.qmdm.license.LicenseService licenseService) {
        this.registry = registry;
        this.licenseService = licenseService;
    }

    /** Каждую минуту: замер состояния парка и объёмов телеметрии. */
    @Scheduled(fixedRateString = "${qmdm.metrics.gauge-interval-ms:60000}")
    @Transactional(readOnly = true)
    public void updateGauges() {
        try {
            updateDeviceGauges();
            updateTelemetryGauges();
            updateRemoteSessionGauge();
            updateLicenseGauges();
        } catch (Exception ex) {
            // Метрики — вспомогательный контур: их сбой не должен влиять на работу сервиса.
            log.debug("Metrics gauge update skipped: {}", ex.getMessage());
        }
    }

    /** Регистрирует (однократно) gauge и выставляет новое значение. */
    private void setGauge(String name, List<Tag> tags, double value) {
        String key = name + "|" + tags;
        AtomicLong holder = holders.computeIfAbsent(key, k -> {
            AtomicLong h = new AtomicLong(0);
            Gauge.builder(name, h, AtomicLong::doubleValue).tags(tags).register(registry);
            return h;
        });
        holder.set((long) value);
    }

    private void updateDeviceGauges() {
        // Устройства по статусам.
        @SuppressWarnings("unchecked")
        List<Object[]> byStatus = entityManager
                .createNativeQuery("select status, count(*) from devices group by status")
                .getResultList();
        for (Object[] row : byStatus) {
            String status = row[0] == null ? "unknown" : row[0].toString();
            setGauge("qmdm.devices.total", List.of(Tag.of("status", status)),
                    ((Number) row[1]).doubleValue());
        }

        // «Онлайн» = есть активность за последние N минут.
        Object online = entityManager.createNativeQuery(
                "select count(*) from devices where last_seen is not null "
                        + "and last_seen > (now() - make_interval(mins => :mins))")
                .setParameter("mins", ONLINE_THRESHOLD_MINUTES)
                .getSingleResult();
        setGauge("qmdm.devices.online", List.of(), ((Number) online).doubleValue());
    }

    private void updateTelemetryGauges() {
        for (String table : TELEMETRY_TABLES) {
            try {
                Object bytes = entityManager
                        .createNativeQuery("select pg_total_relation_size(cast(:tbl as text))")
                        .setParameter("tbl", table)
                        .getSingleResult();
                setGauge("qmdm.telemetry.table.bytes", List.of(Tag.of("table", table)),
                        ((Number) bytes).doubleValue());
            } catch (Exception ex) {
                // Таблицы может не быть на старом стенде — не роняем замер остальных.
                log.debug("Telemetry size gauge skipped for {}: {}", table, ex.getMessage());
            }
        }
    }

    private void updateRemoteSessionGauge() {
        try {
            Object live = entityManager.createNativeQuery(
                    "select count(*) from remote_sessions where status in ('PENDING','ACTIVE')")
                    .getSingleResult();
            setGauge("qmdm.remote.sessions.active", List.of(), ((Number) live).doubleValue());
        } catch (Exception ex) {
            log.debug("Remote session gauge skipped: {}", ex.getMessage());
        }
    }

    /**
     * Gauge лицензии: использовано/лимит абонентов и остаток дней.
     *
     * <p>Значения {@code -1} — «неизвестно» (лимит не задан / дней не определено): так по
     * метрике видно, что лицензирование работает и насколько близко окончание срока.
     * Секретов нет — только числа.
     */
    private void updateLicenseGauges() {
        try {
            com.qmdm.dto.license.LicenseStatusDto status = licenseService.getStatus();
            setGauge("qmdm.license.devices.used", List.of(), status.getUsed());
            setGauge("qmdm.license.devices.limit", List.of(),
                    status.getLimit() == null ? -1 : status.getLimit());
            setGauge("qmdm.license.days.left", List.of(),
                    status.getDaysLeft() == null ? -1 : status.getDaysLeft());
        } catch (Exception ex) {
            log.debug("License gauge skipped: {}", ex.getMessage());
        }
    }
}

