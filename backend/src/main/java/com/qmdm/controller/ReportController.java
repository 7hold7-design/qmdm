package com.qmdm.controller;

import com.qmdm.service.AuditService;
import com.qmdm.service.ReportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * Отчёты панели (CSV).
 *
 * <p>Чтение — {@code device:read}; экспорт аудита — только {@code ROLE_ADMIN}
 * (аудит содержит действия администраторов).
 *
 * <p>Каждая выгрузка фиксируется в журнале аудита ({@code EXPORT}/{@code REPORT}):
 * отчёты содержат данные парка (телеметрию, команды, сам журнал), и факт выгрузки
 * обязан быть восстановим ({@code 04-security-mdm.md} §7). В {@code details} — только
 * параметры выборки, без данных отчёта.
 */
@Slf4j
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;
    private final AuditService auditService;

    /** Инвентаризация парка устройств. */
    @GetMapping("/inventory")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<byte[]> inventory() {
        String content = reportService.inventoryCsv();
        auditExport("inventory", null);
        return csv("inventory.csv", content);
    }

    /** Команды за период. */
    @GetMapping("/commands")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<byte[]> commands(
            @RequestParam(required = false)
                @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false)
                @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        String content = reportService.commandsCsv(from, to);
        auditExport("commands", periodDetails(from, to));
        return csv("commands.csv", content);
    }

    /** Сводка логов (по устройству при необходимости). */
    @GetMapping("/logs-summary")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<byte[]> logsSummary(
            @RequestParam(required = false) String deviceNumber,
            @RequestParam(required = false)
                @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false)
                @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        String content = reportService.logsSummaryCsv(deviceNumber, from, to);
        Map<String, Object> details = periodDetails(from, to);
        if (deviceNumber != null && !deviceNumber.isBlank()) details.put("deviceNumber", deviceNumber);
        auditExport("logs-summary", details);
        return csv("device-logs.csv", content);
    }

    /** Аудит действий администратора. */
    @GetMapping("/audit")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<byte[]> audit(
            @RequestParam(required = false)
                @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false)
                @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        String content = reportService.auditCsv(from, to);
        auditExport("audit", periodDetails(from, to));
        return csv("audit.csv", content);
    }

    /** Отчёт соответствия политике (B1.1). */
    @GetMapping("/compliance")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<byte[]> compliance() {
        String content = reportService.complianceCsv();
        auditExport("compliance", null);
        return csv("compliance.csv", content);
    }

    /**
     * История рассылок сообщений администратора (Этап 2 — выгрузка).
     *
     * <p>Только {@code ROLE_ADMIN}: файл содержит тексты объявлений и цели рассылок — та же область
     * доступа, что у раздела «Сообщения». Выгрузка не должна становиться обходным путём к данным,
     * закрытым для OPERATOR/VIEWER ({@code 04-security-mdm.md} §6).
     */
    @GetMapping("/messages")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<byte[]> messages() {
        String content = reportService.messagesCsv();
        auditExport("messages", null);
        return csv("messages.csv", content);
    }

    /** Фиксирует факт выгрузки отчёта. Секретов и данных отчёта в details нет. */
    private void auditExport(String reportKind, Map<String, Object> details) {
        Map<String, Object> d = details != null ? details : new HashMap<>();
        d.put("report", reportKind);
        auditService.record(AuditService.ACTION_EXPORT, AuditService.ENTITY_REPORT, reportKind, d);
    }

    private static Map<String, Object> periodDetails(LocalDateTime from, LocalDateTime to) {
        Map<String, Object> d = new HashMap<>();
        if (from != null) d.put("from", from);
        if (to != null) d.put("to", to);
        return d;
    }

    private ResponseEntity<byte[]> csv(String filename, String content) {
        byte[] body = content.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + filename)
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(body);
    }
}
