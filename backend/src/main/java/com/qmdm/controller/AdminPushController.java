package com.qmdm.controller;

import com.qmdm.dto.push.AdminPushRequest;
import com.qmdm.dto.push.PushHistoryDto;
import com.qmdm.service.PushService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.format.annotation.DateTimeFormat;
import java.time.LocalDate;
import com.qmdm.dto.push.PushHistoryFilter;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/push")
@RequiredArgsConstructor
@Slf4j
public class AdminPushController {

    private final PushService pushService;
    private final com.qmdm.service.AuditService auditService;

    @GetMapping("/history")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR', 'VIEWER')")
    public ResponseEntity<Page<PushHistoryDto>> history(
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(required = false) String deviceId,
        @RequestParam(required = false) String pushType,
        @RequestParam(required = false) String payload,
        @RequestParam(required = false) String status,
        @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
        @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo) {

    PushHistoryFilter filter = new PushHistoryFilter();
    filter.setDeviceId(deviceId);
    filter.setPushType(pushType);
    filter.setPayload(payload);
    filter.setStatus(status);
    if (dateFrom != null) filter.setDateFrom(dateFrom.atStartOfDay());
    if (dateTo != null) filter.setDateTo(dateTo.atTime(23, 59, 59));

    return ResponseEntity.ok(pushService.getHistory(page, size, filter));
}

    @PostMapping("/send")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> send(@RequestBody AdminPushRequest request) {
        log.info("Admin push request: target={}, type={}", request.getTarget(), request.getMessageType());
        int sent = pushService.sendPush(request);
        auditService.record(com.qmdm.service.AuditService.ACTION_PUSH_SEND,
                com.qmdm.service.AuditService.ENTITY_PUSH, null,
                java.util.Map.of(
                        "target", request.getTarget() != null ? request.getTarget() : "",
                        "messageType", request.getMessageType() != null ? request.getMessageType() : "",
                        "sent", sent
                ));
        return ResponseEntity.ok(Map.of("sent", sent));
    }
}
