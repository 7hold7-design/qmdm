package com.qmdm.controller;

import com.qmdm.dto.DashboardStatsDTO;
import com.qmdm.dto.stats.TimeseriesResponseDto;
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
