package com.qmdm.dto.stats;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Состояние серверов контура для дашборда панели (аддитивный аддендум к статистике).
 *
 * <p>Показывает нагрузку <b>хоста backend</b> (CPU/RAM/диск/load/uptime), состояние JVM и
 * доступность зависимостей контура (БД, Redis, RabbitMQ, MQTT) — чтобы администратор видел
 * «железо» и деградацию, а не только парк устройств.
 *
 * <p><b>Безопасность (04-security-mdm.md §7):</b> наружу уходят только числа и статусы,
 * никаких строк подключения, секретов, произвольных путей. Поле {@code source} различает
 * источник данных (native — локальные метрики JVM/OS; prometheus — внешний мониторинг).
 *
 * <p>Соответствует TS-типу {@code ServersStatus} в {@code frontend/src/types/index.ts}
 * слово в слово (03-api-contracts.md §5).
 */
@Data
public class ServersStatusDto {

    /** Источник данных: {@code native} | {@code prometheus}. */
    private String source;

    /** Момент снятия снимка (стенное время сервера, без зоны). */
    private LocalDateTime capturedAt;

    private HostInfo host;
    private JvmInfo jvm;
    private List<ServiceInfo> services;

    /** Человекочитаемые предупреждения (напр. «диск 86% > 80%»); пусто — всё в норме. */
    private List<String> warnings;

    /** Нагрузка хоста (значения {@code -1} = метрика недоступна на этой платформе). */
    @Data
    public static class HostInfo {
        private double cpuUsagePct;
        private int cpuCores;
        private double loadAvg1m;
        private long ramUsedBytes;
        private long ramTotalBytes;
        private double ramUsagePct;
        private List<DiskInfo> disks;
    }

    /** Использование файловой системы (метка, точка монтирования, байты, процент). */
    @Data
    public static class DiskInfo {
        private String label;
        private String mount;
        private long usedBytes;
        private long totalBytes;
        private double usagePct;
    }

    /** Память/потоки процесса backend. */
    @Data
    public static class JvmInfo {
        private long heapUsedBytes;
        private long heapMaxBytes;
        private double heapUsagePct;
        private int threads;
        private long uptimeSeconds;
    }

    /** Доступность зависимости контура: имя, признак, задержка проверки, детали без секретов. */
    @Data
    public static class ServiceInfo {
        private String name;
        private boolean up;
        private Integer latencyMs;
        private String detail;
    }
}
