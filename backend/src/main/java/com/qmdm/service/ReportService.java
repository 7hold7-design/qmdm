package com.qmdm.service;

import com.qmdm.dto.audit.AuditLogDto;
import com.qmdm.dto.report.CsvReport;
import com.qmdm.model.Command;
import com.qmdm.model.Device;
import com.qmdm.repository.CommandRepository;
import com.qmdm.repository.DeviceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Отчёты панели (CSV-экспорт).
 *
 * <p>Данные готовятся на сервере и отдаются как {@code text/csv} (UTF-8 + BOM).
 * Верхние лимиты строк защищают от выгрузки «всего» на больших парках
 * ({@code 02-server-backend.md} §2.5).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    /** Верхний предел строк в отчёте. */
    public static final int MAX_ROWS = 10000;

    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final DeviceRepository deviceRepository;
    private final CommandRepository commandRepository;
    private final AuditService auditService;
    private final DeviceLogService deviceLogService;
    /** История рассылок сообщений (Этап 2) — для выгрузки в CSV. */
    private final com.qmdm.service.message.MessageService messageService;

    /** Инвентаризация парка устройств. */
    @Transactional(readOnly = true)
    public String inventoryCsv() {
        String[] header = {"deviceId", "name", "model", "manufacturer", "androidVersion", "apiLevel",
                           "status", "configurationId", "groupId", "locked", "lastSeen", "enrolledAt"};
        List<Device> devices = deviceRepository.findAll();
        List<String[]> rows = new ArrayList<>(Math.min(devices.size(), MAX_ROWS));
        for (Device d : devices) {
            if (rows.size() >= MAX_ROWS) break;
            rows.add(new String[]{
                    d.getDeviceId(), d.getName(), d.getModel(), d.getManufacturer(),
                    d.getAndroidVersion(), str(d.getApiLevel()), d.getStatus() != null ? d.getStatus().name() : "",
                    d.getConfigurationId(), d.getGroupId(), String.valueOf(Boolean.TRUE.equals(d.getLocked())),
                    fmt(d.getLastSeen()), fmt(d.getEnrolledAt())
            });
        }
        log.info("Inventory report: {} rows", rows.size());
        return CsvReport.build(header, rows);
    }

    /**
     * Отчёт соответствия политике (B1.1).
     *
     * <p>Колонки: устройство, статус ({@code OK}/{@code VIOLATION}/{@code UNKNOWN}),
     * коды нарушений, время последней оценки. Устройства без применённой политики
     * в отчёт не попадают (статус {@code null}) — иначе отчёт «разбавлялся» бы
     * строками, по которым сказать нечего.
     */
    @Transactional(readOnly = true)
    public String complianceCsv() {
        String[] header = {"deviceId", "name", "model", "complianceStatus",
                           "complianceViolations", "complianceCheckedAt", "lastSeen"};
        List<Device> devices = deviceRepository.findAll();
        List<String[]> rows = new ArrayList<>();
        for (Device d : devices) {
            if (d.getComplianceStatus() == null) continue;
            if (rows.size() >= MAX_ROWS) break;
            rows.add(new String[]{
                    d.getDeviceId(), d.getName(), d.getModel(),
                    d.getComplianceStatus(), d.getComplianceViolations() == null ? "" : d.getComplianceViolations(),
                    fmt(d.getComplianceCheckedAt()), fmt(d.getLastSeen())
            });
        }
        log.info("Compliance report: {} rows", rows.size());
        return CsvReport.build(header, rows);
    }

    /** Команды за период (по createdAt). */
    @Transactional(readOnly = true)
    public String commandsCsv(LocalDateTime from, LocalDateTime to) {
        String[] header = {"createdAt", "deviceId", "type", "status", "sentAt", "completedAt", "errorMessage"};
        List<Command> commands = commandRepository.findAll();
        List<String[]> rows = new ArrayList<>();
        for (Command c : commands) {
            if (rows.size() >= MAX_ROWS) break;
            if (from != null && (c.getCreatedAt() == null || c.getCreatedAt().isBefore(from))) continue;
            if (to != null && (c.getCreatedAt() == null || c.getCreatedAt().isAfter(to))) continue;
            rows.add(new String[]{
                    fmt(c.getCreatedAt()), c.getDeviceId(), c.getType() != null ? c.getType().name() : "",
                    c.getStatus() != null ? c.getStatus().name() : "", fmt(c.getSentAt()),
                    fmt(c.getCompletedAt()), c.getErrorMessage()
            });
        }
        log.info("Commands report: {} rows", rows.size());
        return CsvReport.build(header, rows);
    }

    /** Сводка по логам устройства за период (по времени приёма). */
    @Transactional(readOnly = true)
    public String logsSummaryCsv(String deviceNumber, LocalDateTime from, LocalDateTime to) {
        String[] header = {"deviceNumber", "packageId", "logLevel", "levelName", "timestamp", "receivedAt", "message"};
        com.qmdm.dto.log.DeviceLogFilter f = new com.qmdm.dto.log.DeviceLogFilter();
        f.setDeviceNumber(deviceNumber);
        f.setPage(0);
        // Экспорт вне постраничного UI: лимит отчёта (MAX_ROWS), а не кламп панели (500).
        f.setSize(MAX_ROWS);
        List<com.qmdm.dto.log.DeviceLogEntryDto> entries =
                deviceLogService.exportForReport(f);
        List<String[]> rows = new ArrayList<>();
        for (var e : entries) {
            if (from != null && e.getReceivedAt() != null && e.getReceivedAt().isBefore(from)) continue;
            if (to != null && e.getReceivedAt() != null && e.getReceivedAt().isAfter(to)) continue;
            rows.add(new String[]{
                    e.getDeviceNumber(), e.getPackageId(), str(e.getLogLevel()), e.getLevelName(),
                    str(e.getTimestamp()), fmt(e.getReceivedAt()), e.getMessage()
            });
        }
        log.info("Logs summary report: {} rows", rows.size());
        return CsvReport.build(header, rows);
    }

    /** Аудит действий администратора за период. */
    @Transactional(readOnly = true)
    public String auditCsv(LocalDateTime from, LocalDateTime to) {
        String[] header = {"createdAt", "username", "action", "entityType", "entityId", "ipAddress", "details"};
        List<AuditLogDto> logs = auditService.export(from, to, MAX_ROWS);
        List<String[]> rows = new ArrayList<>(logs.size());
        for (AuditLogDto a : logs) {
            rows.add(new String[]{
                    a.getCreatedAt() != null ? DTF.format(a.getCreatedAt().toLocalDateTime()) : "",
                    a.getUsername(), a.getAction(), a.getEntityType(), a.getEntityId(),
                    a.getIpAddress(), a.getDetails() != null ? a.getDetails().toString() : ""
            });
        }
        log.info("Audit report: {} rows", rows.size());
        return CsvReport.build(header, rows);
    }

    private static String str(Object v) { return v == null ? "" : String.valueOf(v); }

    /**
     * История рассылок сообщений администратора (Этап 2): текст, цель и статистика доставки.
     *
     * <p><b>Почему отдельный отчёт.</b> Раздел «Сообщения» показывает те же данные постранично,
     * но администратору нужен файл для разбора/передачи (кто что объявлял и дошло ли). Текст —
     * недоверенный ввод из панели: {@code CsvReport} экранирует разделители и нейтрализует
     * «инъекцию формул» Excel, поэтому ячейка с текстом, начинающимся с {@code =}, не выполнится.
     */
    public String messagesCsv() {
        String[] header = {"Отправлено", "Отправитель", "Заголовок", "Текст", "Важность",
                "Требует подтверждения", "Кому", "Цель", "Получателей", "Показано",
                "Прочитано", "Не доставлено", "Отменена"};
        List<String[]> rows = new ArrayList<>();
        for (com.qmdm.dto.message.MessageBroadcastDto m : messageService.historyForExport(MAX_ROWS)) {
            com.qmdm.dto.message.MessageBroadcastDto.Stats s = m.getStats();
            rows.add(new String[]{
                    fmt(m.getCreatedAt()), str(m.getCreatedBy()), str(m.getTitle()), str(m.getBody()),
                    str(m.getSeverity()), Boolean.TRUE.equals(m.getRequireAck()) ? "да" : "нет",
                    str(m.getTarget()), str(m.getTargetId()),
                    str(s == null ? m.getRecipients() : s.getRecipients()),
                    str(s == null ? 0 : s.getDelivered()),
                    str(s == null ? 0 : s.getRead()),
                    str(s == null ? 0 : s.getFailed()),
                    Boolean.TRUE.equals(m.getCancelled()) ? "да" : "нет"
            });
        }
        log.info("Messages report: {} rows", rows.size());
        return CsvReport.build(header, rows);
    }

    private static String fmt(LocalDateTime v) { return v == null ? "" : DTF.format(v); }
}
