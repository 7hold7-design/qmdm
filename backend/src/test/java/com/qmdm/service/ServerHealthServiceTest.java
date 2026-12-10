package com.qmdm.service;

import com.qmdm.dto.stats.ServersStatusDto.DiskInfo;
import com.qmdm.dto.stats.ServersStatusDto.HostInfo;
import com.qmdm.dto.stats.ServersStatusDto.ServiceInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Чистая логика {@link ServerHealthService}: имена сервисов и предупреждения.
 * Метрики хоста/JVM в тестах не читаются (зависят от платформы) — проверяются пороги и маппинг.
 */
class ServerHealthServiceTest {

    @Test
    @DisplayName("displayName убирает суффикс HealthIndicator и делает первую букву строчной")
    void displayNameStripsSuffix() {
        assertEquals("db", ServerHealthService.displayName("dbHealthIndicator"));
        assertEquals("redis", ServerHealthService.displayName("redisHealthIndicator"));
        assertEquals("diskSpace", ServerHealthService.displayName("diskSpaceHealthIndicator"));
        assertEquals("custom", ServerHealthService.displayName("custom"));
    }

    @Test
    @DisplayName("Всё в норме — предупреждений нет")
    void noWarningsWhenHealthy() {
        HostInfo host = host(50, 40, 70);
        List<ServiceInfo> services = List.of(service("db", true), service("redis", true));

        assertTrue(ServerHealthService.buildWarnings(host, services).isEmpty());
    }

    @Test
    @DisplayName("Диск ≥ 80% даёт предупреждение с меткой и процентом")
    void diskWarning() {
        HostInfo host = host(10, 10, 86);

        List<String> warnings = ServerHealthService.buildWarnings(host, List.of());

        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("root"), warnings.get(0));
        assertTrue(warnings.get(0).contains("86"), warnings.get(0));
    }

    @Test
    @DisplayName("CPU и RAM выше порога — предупреждения")
    void cpuAndRamWarnings() {
        HostInfo host = host(95, 92, 10);

        List<String> warnings = ServerHealthService.buildWarnings(host, List.of());

        assertEquals(2, warnings.size());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("CPU")), warnings.toString());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("RAM")), warnings.toString());
    }

    @Test
    @DisplayName("Недоступный сервис даёт предупреждение")
    void serviceDownWarning() {
        List<ServiceInfo> services = List.of(service("rabbit", false));

        List<String> warnings = ServerHealthService.buildWarnings(host(1, 1, 1), services);

        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("rabbit"), warnings.get(0));
    }

    @Test
    @DisplayName("parseMeminfoKb разбирает строки /proc/meminfo")
    void parseMeminfoKbWorks() {
        assertEquals(16376636, ServerHealthService.parseMeminfoKb("MemTotal:       16376636 kB"));
        assertEquals(14479736, ServerHealthService.parseMeminfoKb("MemAvailable:   14479736 kB"));
        assertEquals(-1, ServerHealthService.parseMeminfoKb("garbage"));
    }

    private static HostInfo host(double cpuPct, double ramPct, double diskPct) {
        DiskInfo disk = new DiskInfo();
        disk.setLabel("root");
        disk.setMount("/");
        disk.setUsagePct(diskPct);

        HostInfo host = new HostInfo();
        host.setCpuUsagePct(cpuPct);
        host.setRamUsagePct(ramPct);
        List<DiskInfo> disks = new ArrayList<>();
        disks.add(disk);
        host.setDisks(disks);
        return host;
    }

    private static ServiceInfo service(String name, boolean up) {
        ServiceInfo s = new ServiceInfo();
        s.setName(name);
        s.setUp(up);
        return s;
    }
}
