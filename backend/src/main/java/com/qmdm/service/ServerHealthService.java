package com.qmdm.service;

import com.qmdm.dto.stats.ServersStatusDto;
import com.qmdm.dto.stats.ServersStatusDto.DiskInfo;
import com.qmdm.dto.stats.ServersStatusDto.HostInfo;
import com.qmdm.dto.stats.ServersStatusDto.JvmInfo;
import com.qmdm.dto.stats.ServersStatusDto.ServiceInfo;
import com.qmdm.mqtt.MqttHealthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.actuate.health.Status;
import org.springframework.stereotype.Service;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Состояние серверов контура для дашборда (аддендум к статистике панели).
 *
 * <p><b>Что показывает и почему так.</b> Панель ранее знала только про парк устройств, но не про
 * «железо» контура. Здесь — нагрузка хоста backend (CPU/RAM/диск/load), процесс JVM (heap/потоки)
 * и доступность зависимостей (БД, Redis, RabbitMQ, MQTT).
 *
 * <p><b>Источник — локальные средства JVM/OS, без Prometheus.</b> На боевом хосте профиль
 * {@code monitoring} не поднят (ограничение по диску), поэтому метрики читаются напрямую:
 * {@code com.sun.management.OperatingSystemMXBean} (CPU/RAM), {@link java.nio.file.FileStore}
 * (диски), {@link Runtime} (cores/uptime). Доступность зависимостей — из уже собранных
 * Spring Boot {@link HealthIndicator} (db/redis/diskSpace/ping/rabbit) и {@link MqttHealthService}.
 *
 * <p><b>Безопасность (04-security-mdm.md §7):</b> только числа/статусы, никаких секретов и
 * произвольных путей. Проверки кэшируются на {@link #CACHE_TTL_MS}, чтобы опрос дашборда не
 * бил по БД/брокеру при каждом рендере.
 *
 * <p><b>Семантика.</b> CPU/RAM — «как их видит JVM» (в контейнере без cgroup-изоляции это хост).
 * Диски дедуплицируются по файловой системе (root/uploads/artifacts на одном хосте = одна запись).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ServerHealthService {

    /** Кэш снимка: проверки зависимостей «дорогие» (запросы к БД/брокеру). */
    private static final long CACHE_TTL_MS = 10_000;

    /** Пороги предупреждений (проценты). */
    static final double DISK_WARN_PCT = 80.0;
    static final double CPU_WARN_PCT = 90.0;
    static final double RAM_WARN_PCT = 90.0;

    /** Точки монтирования для отчёта по диску (метка → путь). Дубликаты ФС схлопываются. */
    private static final String[][] DISK_PATHS = {
            {"root", "/"},
            {"uploads", "/app/uploads"},
            {"artifacts", "/app/artifacts"},
    };

    /** Все Spring Boot health-индикаторы контекста (ключ — имя бина). */
    private final Map<String, HealthIndicator> healthIndicators;
    private final MqttHealthService mqttHealthService;

    private volatile ServersStatusDto cached;
    private volatile long cachedAtMs;

    /** Снимок состояния (кэш {@link #CACHE_TTL_MS}); при ошибке чтения метрик возвращает «—». */
    public ServersStatusDto snapshot() {
        ServersStatusDto local = cached;
        if (local != null && System.currentTimeMillis() - cachedAtMs < CACHE_TTL_MS) {
            return local;
        }
        synchronized (this) {
            if (cached != null && System.currentTimeMillis() - cachedAtMs < CACHE_TTL_MS) {
                return cached;
            }
            ServersStatusDto fresh = build();
            cached = fresh;
            cachedAtMs = System.currentTimeMillis();
            return fresh;
        }
    }

    private ServersStatusDto build() {
        HostInfo host = readHost();
        JvmInfo jvm = readJvm();
        List<ServiceInfo> services = readServices();

        ServersStatusDto dto = new ServersStatusDto();
        dto.setSource("native");
        dto.setCapturedAt(LocalDateTime.now());
        dto.setHost(host);
        dto.setJvm(jvm);
        dto.setServices(services);
        dto.setWarnings(buildWarnings(host, services));
        return dto;
    }

    // ===== Хост =====

    private HostInfo readHost() {
        HostInfo host = new HostInfo();
        host.setCpuCores(Runtime.getRuntime().availableProcessors());

        double cpuPct = -1;
        double load = -1;
        try {
            java.lang.management.OperatingSystemMXBean base = ManagementFactory.getOperatingSystemMXBean();
            load = base.getSystemLoadAverage();
            if (base instanceof com.sun.management.OperatingSystemMXBean os) {
                double cpu = os.getCpuLoad();
                if (!Double.isNaN(cpu) && cpu >= 0) {
                    cpuPct = round1(cpu * 100);
                }
            }
        } catch (Exception e) {
            // Метрики недоступны на платформе — не роняем дашборд, отдаём «неизвестно» (-1).
            log.debug("host metrics unavailable: {}", e.getMessage());
        }

        // RAM: предпочитаем MemAvailable из /proc/meminfo (Linux). getFreeMemorySize() отдаёт MemFree —
        // БЕЗ вытесняемого page cache (buff/cache), из-за чего «занято» выглядело как ~94%, хотя
        // реальный запас был ~86%. MemAvailable = свободно + вытесняемый кэш (то, что ядро отдаст
        // приложению) — совпадает с node-exporter/Grafana. Fallback — MXBean (не-Linux).
        long ramTotal = -1;
        long ramUsed = -1;
        long[] mem = readMemInfo();
        if (mem != null) {
            ramTotal = mem[0];
            ramUsed = mem[0] - Math.max(0, mem[1]);
        } else if (ManagementFactory.getOperatingSystemMXBean()
                instanceof com.sun.management.OperatingSystemMXBean os) {
            long total = os.getTotalMemorySize();
            long free = os.getFreeMemorySize();
            if (total > 0) {
                ramTotal = total;
                ramUsed = total - Math.max(0, free);
            }
        }

        host.setCpuUsagePct(cpuPct);
        host.setLoadAvg1m(load < 0 ? -1 : round2(load));
        host.setRamTotalBytes(ramTotal);
        host.setRamUsedBytes(ramUsed);
        host.setRamUsagePct(ramTotal > 0 ? round1(ramUsed * 100.0 / ramTotal) : -1);
        host.setDisks(readDisks());
        return host;
    }

    /**
     * Читает {@code MemTotal}/{@code MemAvailable} из {@code /proc/meminfo} (Linux).
     *
     * <p>Возвращает {@code [totalBytes, availableBytes]} или {@code null}, если файл недоступен
     * (не-Linux / нет прав) — тогда вызывающий использует MXBean-фолбэк. В контейнере без lxcfs
     * это значения ХОСТА — именно то, что показывает host-мониторинг (node-exporter).
     */
    static long[] readMemInfo() {
        try {
            long totalKb = -1;
            long availKb = -1;
            for (String line : Files.readAllLines(Path.of("/proc/meminfo"))) {
                if (totalKb < 0 && line.startsWith("MemTotal:")) {
                    totalKb = parseMeminfoKb(line);
                } else if (availKb < 0 && line.startsWith("MemAvailable:")) {
                    availKb = parseMeminfoKb(line);
                }
                if (totalKb > 0 && availKb >= 0) {
                    return new long[]{totalKb * 1024, availKb * 1024};
                }
            }
        } catch (Exception e) {
            log.debug("/proc/meminfo unavailable: {}", e.getMessage());
        }
        return null;
    }

    /** {@code "MemTotal:  16376636 kB"} → {@code 16376636} (в kB); при ошибке разбора — {@code -1}. */
    static long parseMeminfoKb(String line) {
        String[] parts = line.trim().split("\\s+");
        try {
            return Long.parseLong(parts[1]);
        } catch (Exception e) {
            return -1;
        }
    }


    private List<DiskInfo> readDisks() {
        // Дедупликация по файловой системе: root/uploads/artifacts на одном хосте — одна запись.
        Map<String, DiskInfo> unique = new LinkedHashMap<>();
        for (String[] entry : DISK_PATHS) {
            String label = entry[0];
            String path = entry[1];
            try {
                Path p = Path.of(path);
                if (!Files.exists(p)) {
                    continue;
                }
                FileStore store = Files.getFileStore(p);
                long total = store.getTotalSpace();
                if (total <= 0) {
                    continue;
                }
                long used = total - store.getUsableSpace();
                String key = store.name() + "|" + store.type();
                if (unique.containsKey(key)) {
                    continue;
                }
                DiskInfo disk = new DiskInfo();
                disk.setLabel(label);
                disk.setMount(p.toString());
                disk.setTotalBytes(total);
                disk.setUsedBytes(used);
                disk.setUsagePct(round1(used * 100.0 / total));
                unique.put(key, disk);
            } catch (Exception e) {
                log.debug("disk probe failed for {}: {}", path, e.getMessage());
            }
        }
        return new ArrayList<>(unique.values());
    }

    // ===== JVM =====

    private JvmInfo readJvm() {
        JvmInfo jvm = new JvmInfo();
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        long used = heap.getUsed();
        long max = heap.getMax() > 0 ? heap.getMax() : heap.getCommitted();
        jvm.setHeapUsedBytes(used);
        jvm.setHeapMaxBytes(max);
        jvm.setHeapUsagePct(max > 0 ? round1(used * 100.0 / max) : -1);
        jvm.setThreads(ManagementFactory.getThreadMXBean().getThreadCount());
        jvm.setUptimeSeconds(ManagementFactory.getRuntimeMXBean().getUptime() / 1000);
        return jvm;
    }

    // ===== Зависимости =====

    private List<ServiceInfo> readServices() {
        List<ServiceInfo> out = new ArrayList<>();
        // TreeMap — стабильный порядок (db, diskSpace, ping, rabbit, redis) независимо от бина.
        Map<String, HealthIndicator> sorted = new TreeMap<>(healthIndicators);
        for (Map.Entry<String, HealthIndicator> entry : sorted.entrySet()) {
            long startedAt = System.nanoTime();
            Health health;
            try {
                health = entry.getValue().health();
            } catch (Exception e) {
                health = Health.down(e).build();
            }
            int latencyMs = (int) ((System.nanoTime() - startedAt) / 1_000_000);
            ServiceInfo service = new ServiceInfo();
            service.setName(displayName(entry.getKey()));
            service.setUp(Status.UP.equals(health.getStatus()));
            service.setLatencyMs(latencyMs);
            if (!Status.UP.equals(health.getStatus())) {
                service.setDetail(truncate(health.getStatus().getCode()));
            }
            out.add(service);
        }

        // MQTT-канал (не является HealthIndicator; состояние ведёт MqttHealthService).
        MqttHealthService.Snapshot mqtt = mqttHealthService.snapshot();
        ServiceInfo mqttService = new ServiceInfo();
        mqttService.setName("mqtt");
        mqttService.setUp(mqtt.healthy());
        if (!mqtt.healthy()) {
            mqttService.setDetail(truncate(mqtt.lastError() != null ? mqtt.lastError() : "канал не готов"));
        }
        out.add(mqttService);
        return out;
    }

    /** `dbHealthIndicator` → `db`; `diskSpaceHealthIndicator` → `diskSpace`. */
    static String displayName(String beanName) {
        String name = beanName.endsWith("HealthIndicator")
                ? beanName.substring(0, beanName.length() - "HealthIndicator".length())
                : beanName;
        return name.isEmpty() ? beanName : Character.toLowerCase(name.charAt(0)) + name.substring(1);
    }

    // ===== Предупреждения (чистая функция — покрывается unit-тестом) =====

    static List<String> buildWarnings(HostInfo host, List<ServiceInfo> services) {
        List<String> warnings = new ArrayList<>();
        if (host != null) {
            if (host.getDisks() != null) {
                for (DiskInfo disk : host.getDisks()) {
                    if (disk.getUsagePct() >= DISK_WARN_PCT) {
                        warnings.add("Диск «" + disk.getLabel() + "» заполнен на " + pct(disk.getUsagePct()) + "%");
                    }
                }
            }
            if (host.getCpuUsagePct() >= CPU_WARN_PCT) {
                warnings.add("Высокая загрузка CPU: " + pct(host.getCpuUsagePct()) + "%");
            }
            if (host.getRamUsagePct() >= RAM_WARN_PCT) {
                warnings.add("Высокая занятость RAM: " + pct(host.getRamUsagePct()) + "%");
            }
        }
        if (services != null) {
            for (ServiceInfo service : services) {
                if (!service.isUp()) {
                    warnings.add("Сервис «" + service.getName() + "» недоступен");
                }
            }
        }
        return warnings;
    }

    private static String pct(double value) {
        return String.format(Locale.ROOT, "%.0f", value);
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= 160 ? value : value.substring(0, 160);
    }
}
