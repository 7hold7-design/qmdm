package com.qmdm.controller;

import com.qmdm.dto.DashboardStatsDTO;
import com.qmdm.dto.stats.MqttStatusDto;
import com.qmdm.dto.stats.ServersStatusDto;
import com.qmdm.dto.stats.TimeseriesResponseDto;
import com.qmdm.service.ServerHealthService;
import com.qmdm.service.StatsService;
import com.qmdm.service.TimeseriesService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/stats")
@RequiredArgsConstructor
@Slf4j
public class StatsController {
    
    private final StatsService statsService;
    private final TimeseriesService timeseriesService;
    private final com.qmdm.mqtt.MqttHealthService mqttHealthService;
    private final ServerHealthService serverHealthService;
    
    @GetMapping("/dashboard")
    @PreAuthorize("hasAuthority('stats:read')")
    public ResponseEntity<DashboardStatsDTO> getDashboardStats() {
        return ResponseEntity.ok(statsService.getDashboardStats());
    }

    /**
     * Аналитика таймсерий устройств (G13).
     *
     * @param range период: {@code 24h} (по умолчанию) | {@code 7d} | {@code 30d} | {@code 90d}.
     *              Значение вне набора приводится сервисом к {@code 7d} — это не ошибка клиента,
     *              а безопасный откат (панель и так ограничивает выбор).
     */
    @GetMapping("/timeseries")
    @PreAuthorize("hasAuthority('stats:read')")
    public ResponseEntity<TimeseriesResponseDto> getTimeseries(
            @RequestParam(value = "range", required = false) String range) {
        return ResponseEntity.ok(timeseriesService.getTimeseries(range));
    }

    /**
     * Состояние MQTT-канала публикации (F2).
     *
     * <p>Отвечает на вопрос «почему команды не приходят мгновенно»: без MQTT сервер не может
     * опубликовать ни одного push, команды доставляются только 15-минутным опросом устройства,
     * а удалённое управление не стартует вовсе. Секретов в ответе нет — только признак,
     * времена попыток и текст ошибки (см. {@link MqttStatusDto}).
     */
    @GetMapping("/mqtt")
    @PreAuthorize("hasAuthority('stats:read')")
    public ResponseEntity<MqttStatusDto> getMqttStatus() {
        return ResponseEntity.ok(toDto(mqttHealthService.snapshot()));
    }

    /**
     * Состояние серверов контура (аддендум к статистике): нагрузка хоста backend (CPU/RAM/диск/load),
     * JVM (heap/потоки) и доступность зависимостей (БД, Redis, RabbitMQ, MQTT).
     *
     * <p>Аддитивный маршрут контура панели; секретов в ответе нет (числа и статусы). Источник —
     * локальные метрики JVM/OS (без Prometheus), см. {@link ServerHealthService}.
     */
    @GetMapping("/servers")
    @PreAuthorize("hasAuthority('stats:read')")
    public ResponseEntity<ServersStatusDto> getServersStatus() {
        return ResponseEntity.ok(serverHealthService.snapshot());
    }

    /** Маппинг снимка состояния MQTT в DTO панели (контракт, а не бизнес-логика). */
    private static MqttStatusDto toDto(com.qmdm.mqtt.MqttHealthService.Snapshot snapshot) {
        MqttStatusDto dto = new MqttStatusDto();
        dto.setHealthy(snapshot.healthy());
        dto.setLastSuccessAt(toUtc(snapshot.lastSuccessAt()));
        dto.setLastFailureAt(toUtc(snapshot.lastFailureAt()));
        dto.setLastError(truncate(snapshot.lastError()));
        dto.setConsecutiveFailures(snapshot.consecutiveFailures());
        return dto;
    }

    private static java.time.OffsetDateTime toUtc(java.time.Instant instant) {
        return instant == null ? null : instant.atOffset(java.time.ZoneOffset.UTC);
    }

    /** Причина сбоя — диагностическое поле: обрезаем, чтобы ответ не разрастался. */
    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= 200 ? value : value.substring(0, 200);
    }

    @GetMapping("/whoami")
    public ResponseEntity<?> whoami() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return ResponseEntity.ok(Map.of(
            "name", auth.getName(),
            "authorities", auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toList()),
            "authenticated", auth.isAuthenticated()
        ));
    }
}
