package com.qmdm.controller;

import com.qmdm.dto.log.DeviceLogEntryDto;
import com.qmdm.dto.log.DeviceLogFilter;
import com.qmdm.service.AuditService;
import com.qmdm.service.DeviceLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/device-logs")
@RequiredArgsConstructor
public class DeviceLogController {

    private final DeviceLogService deviceLogService;
    /** Массовое удаление телеметрии — событие, о котором аудит обязан знать. */
    private final AuditService auditService;

    /** Список с фильтрами и пагинацией. Пример:
     *  GET /api/device-logs?deviceNumber=123&minLevel=4&search=error&page=0&size=50&sort=timestamp,desc
     */
    @GetMapping
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<Page<DeviceLogEntryDto>> search(@ModelAttribute DeviceLogFilter filter) {
        return ResponseEntity.ok(deviceLogService.search(filter));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<DeviceLogEntryDto> getOne(@PathVariable Long id) {
        DeviceLogEntryDto dto = deviceLogService.getById(id);
        return dto == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(dto);
    }

    /** Очистка логов старше даты. Пример: DELETE /api/device-logs/purge?before=2025-01-01T00:00:00 */
    @DeleteMapping("/purge")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<Map<String, Integer>> purge(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime before) {
        int deleted = deviceLogService.purgeOlderThan(before);
        Map<String, Object> details = new HashMap<>();
        details.put("scope", "all");
        details.put("before", before);
        details.put("deleted", deleted);
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_DEVICE_LOG, null, details);
        return ResponseEntity.ok(Map.of("deleted", deleted));
    }

    /** Очистка логов конкретного устройства */
    @DeleteMapping("/device/{deviceNumber}")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<Map<String, Integer>> purgeDevice(@PathVariable String deviceNumber) {
        int deleted = deviceLogService.purgeByDevice(deviceNumber);
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_DEVICE_LOG, deviceNumber,
                Map.of("scope", "device", "deleted", deleted));
        return ResponseEntity.ok(Map.of("deleted", deleted));
    }

    /** Справочник имён уровней для UI-селекта */
    @GetMapping("/levels")
    public ResponseEntity<Map<Integer, String>> levels() {
        return ResponseEntity.ok(Map.of(
                5, "VERBOSE",
                4, "DEBUG",
                3, "INFO",
                2, "WARN",
                1, "ERROR"
        ));
    }
}
