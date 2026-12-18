package com.qmdm.service;

import com.qmdm.dto.audit.AuditLogDto;
import com.qmdm.dto.log.DeviceLogEntryDto;
import com.qmdm.dto.log.DeviceLogFilter;
import com.qmdm.model.Command;
import com.qmdm.model.Device;
import com.qmdm.repository.CommandRepository;
import com.qmdm.repository.DeviceRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты CSV-отчётов панели ({@link ReportService}).
 *
 * <p>Проверяются: формат (BOM + разделитель {@code ;}), жёсткий верхний лимит строк
 * (защита от выгрузки «всего» на больших парках, {@code 02-server-backend.md} §2.5),
 * фильтрация по периоду и передача лимита в сервис логов (иначе отчёт молча
 * обрезался бы клампом панели {@code size ≤ 500}).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReportServiceTest {

    @Mock
    private DeviceRepository deviceRepository;
    @Mock
    private CommandRepository commandRepository;
    @Mock
    private AuditService auditService;
    @Mock
    private DeviceLogService deviceLogService;
    /** История рассылок сообщений — источник отчёта «messages». */
    @Mock
    private com.qmdm.service.message.MessageService messageService;

    @InjectMocks
    private ReportService service;

    @Test
    @DisplayName("messagesCsv: BOM, статистика доставки и нейтрализация формулы в тексте объявления")
    void messagesCsvIncludesStatsAndNeutralizesFormulas() {
        com.qmdm.dto.message.MessageBroadcastDto dto = new com.qmdm.dto.message.MessageBroadcastDto();
        dto.setId("m1");
        dto.setCreatedAt(LocalDateTime.of(2026, 12, 18, 12, 0));
        dto.setCreatedBy("admin");
        dto.setTitle("Заголовок");
        dto.setBody("=1+1; строка");
        dto.setSeverity("WARNING");
        dto.setRequireAck(true);
        dto.setTarget("ALL");
        dto.setCancelled(false);
        com.qmdm.dto.message.MessageBroadcastDto.Stats stats =
                new com.qmdm.dto.message.MessageBroadcastDto.Stats();
        stats.setRecipients(3);
        stats.setDelivered(2);
        stats.setRead(1);
        stats.setFailed(1);
        dto.setStats(stats);
        when(messageService.historyForExport(anyInt())).thenReturn(List.of(dto));

        String csv = service.messagesCsv();

        // Формат как у остальных отчётов: BOM (Excel + кириллица) и разделитель `;`.
        assertTrue(csv.startsWith("\uFEFF"), "CSV должен начинаться с BOM");
        assertTrue(csv.contains("\"Отправлено\";\"Отправитель\""), "ожидается заголовок с разделителем ;");
        // Текст объявления — недоверенный ввод: формула нейтрализована, `;` внутри ячейки экранирован.
        assertTrue(csv.contains("\"'=1+1; строка\""), "формула Excel должна быть нейтрализована");
        // Статистика доставки попадает в файл (получателей; показано; прочитано; не доставлено).
        assertTrue(csv.contains("\"3\";\"2\";\"1\";\"1\""), "ожидается статистика рассылки");
    }

    private static Device device(String deviceId, String name) {
        Device d = new Device();
        d.setId("uuid-" + deviceId);
        d.setDeviceId(deviceId);
        d.setName(name);
        d.setStatus(Device.DeviceStatus.ACTIVE);
        return d;
    }

    private static Command command(String deviceId, LocalDateTime createdAt) {
        Command c = new Command();
        c.setDeviceId(deviceId);
        c.setType(Command.CommandType.REBOOT);
        c.setStatus(Command.CommandStatus.COMPLETED);
        c.setCreatedAt(createdAt);
        return c;
    }

    @Test
    @DisplayName("Инвентаризация: BOM + заголовок + разделитель ';'")
    void inventoryHasBomAndHeader() {
        when(deviceRepository.findAll()).thenReturn(List.of(device("dev-1", "Склад №1")));

        String csv = service.inventoryCsv();

        assertTrue(csv.startsWith("\uFEFF"), "отчёт должен начинаться с BOM (Excel + UTF-8)");
        assertTrue(csv.contains("\"deviceId\";\"name\";"), "разделитель — ';'");
        assertTrue(csv.contains("\"dev-1\";\"Склад №1\""));
        assertTrue(csv.contains("\r\n"), "строки разделяются CRLF");
    }

    @Test
    @DisplayName("Инвентаризация: строк не больше MAX_ROWS (лимит отчёта)")
    void inventoryRespectsRowLimit() {
        List<Device> many = new ArrayList<>(ReportService.MAX_ROWS + 500);
        for (int i = 0; i < ReportService.MAX_ROWS + 500; i++) {
            many.add(device("dev-" + i, "D" + i));
        }
        when(deviceRepository.findAll()).thenReturn(many);

        String csv = service.inventoryCsv();

        long dataLines = csv.lines().count() - 1; // минус заголовок
        assertEquals(ReportService.MAX_ROWS, dataLines);
    }

    @Test
    @DisplayName("Команды: период фильтруется по createdAt")
    void commandsFilterByPeriod() {
        LocalDateTime keep = LocalDateTime.of(2026, 11, 10, 12, 0);
        when(commandRepository.findAll()).thenReturn(List.of(
                command("dev-1", keep),
                command("dev-2", LocalDateTime.of(2026, 1, 1, 0, 0)),
                command("dev-3", LocalDateTime.of(2026, 12, 31, 23, 59))));

        String csv = service.commandsCsv(LocalDateTime.of(2026, 11, 1, 0, 0),
                LocalDateTime.of(2026, 11, 30, 23, 59));

        assertTrue(csv.contains("\"dev-1\""));
        assertFalse(csv.contains("\"dev-2\""), "запись до периода не попадает");
        assertFalse(csv.contains("\"dev-3\""), "запись после периода не попадает");
        assertEquals(2, csv.lines().count()); // заголовок + 1 строка
    }

    @Test
    @DisplayName("Сводка логов: лимит MAX_ROWS передаётся в сервис (не кламп панели 500)")
    void logsSummaryPassesReportLimit() {
        when(deviceLogService.exportForReport(any(DeviceLogFilter.class))).thenReturn(List.of());

        service.logsSummaryCsv("dev-1", null, null);

        var captor = ArgumentCaptor.forClass(DeviceLogFilter.class);
        verify(deviceLogService).exportForReport(captor.capture());
        assertEquals(ReportService.MAX_ROWS, captor.getValue().getSize());
        assertEquals("dev-1", captor.getValue().getDeviceNumber());
    }

    @Test
    @DisplayName("Сводка логов: фильтр по времени приёма (receivedAt)")
    void logsSummaryFiltersByReceivedAt() {
        DeviceLogEntryDto inside = new DeviceLogEntryDto();
        inside.setDeviceNumber("dev-1");
        inside.setMessage("inside");
        inside.setReceivedAt(LocalDateTime.of(2026, 11, 10, 10, 0));

        DeviceLogEntryDto outside = new DeviceLogEntryDto();
        outside.setDeviceNumber("dev-1");
        outside.setMessage("outside");
        outside.setReceivedAt(LocalDateTime.of(2026, 11, 20, 10, 0));

        when(deviceLogService.exportForReport(any(DeviceLogFilter.class)))
                .thenReturn(List.of(inside, outside));

        String csv = service.logsSummaryCsv("dev-1",
                LocalDateTime.of(2026, 11, 1, 0, 0), LocalDateTime.of(2026, 11, 15, 0, 0));

        assertTrue(csv.contains("\"inside\""));
        assertFalse(csv.contains("\"outside\""));
        assertEquals(2, csv.lines().count());
    }

    @Test
    @DisplayName("Аудит: делегирует в auditService.export с лимитом MAX_ROWS")
    void auditDelegatesToExport() {
        when(auditService.export(any(), any(), anyInt())).thenReturn(List.of());

        service.auditCsv(null, null);

        verify(auditService).export(null, null, ReportService.MAX_ROWS);
    }

    @Test
    @DisplayName("Аудит: детали сериализуются в колонку details (текст)")
    void auditRendersDetails() {
        AuditLogDto dto = new AuditLogDto();
        dto.setAction("DELETE");
        dto.setEntityType("DEVICE");
        dto.setEntityId("dev-9");
        dto.setUsername("admin");
        dto.setDetails(Map.of("deleted", 3));
        when(auditService.export(any(), any(), anyInt())).thenReturn(List.of(dto));

        String csv = service.auditCsv(null, null);

        assertTrue(csv.contains("\"admin\""));
        assertTrue(csv.contains("\"DELETE\""));
        assertTrue(csv.contains("deleted=3"), "details попадают в отчёт как текст");
    }
}
