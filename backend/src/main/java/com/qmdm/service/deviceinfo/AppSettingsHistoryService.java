package com.qmdm.service.deviceinfo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.dto.deviceinfo.AppSettingHistoryDto;
import com.qmdm.dto.hmdm.ApplicationSetting;
import com.qmdm.dto.hmdm.DeviceInfo;
import com.qmdm.model.Alert;
import com.qmdm.model.Device;
import com.qmdm.model.DeviceAppSettingsHistory;
import com.qmdm.repository.DeviceAppSettingsHistoryRepository;
import com.qmdm.service.AlertService;
import com.qmdm.service.AlertSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * История изменений «Настроек приложений» (техдолг №45.3, срез 3).
 *
 * <p><b>Запись ({@link #recordTransitions}).</b> Вызывается из {@code DeviceService.processDeviceInfo}
 * в той же транзакции, что и обновление снимка {@code devices.info} (класс {@code DeviceService}
 * помечен {@code @Transactional}), и <b>до</b> перезаписи снимка — поэтому предыдущее состояние
 * берётся из старого JSON {@code devices.info}. В журнал попадают только реальные переходы
 * ({@link AppSettingsHistoryPolicy}). Значения — уже санитизированные (недоверенный ввод).
 *
 * <p><b>Чтение ({@link #page}).</b> Постранично, новейшие первыми; размер страницы клампится.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppSettingsHistoryService {

    /** Максимум записей истории на страницу (защита от «size=100000»). */
    private static final int MAX_PAGE_SIZE = 500;

    /** Максимум оповещений на один отчёт (защита от «шторма» от сбойного/подделанного клиента). */
    private static final int MAX_ALERTS_PER_REPORT = 20;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final DeviceAppSettingsHistoryRepository repository;
    /** Настройки оповещений: включатель «оповещать об изменениях настроек» (№45.3, срез 4). */
    private final AlertSettingsService alertSettingsService;
    /** Создание оповещений (журнал + SSE + внешние каналы после коммита). */
    private final AlertService alertService;

    /**
     * Записывает переходы между предыдущим снимком устройства и текущим.
     *
     * @param previousInfoJson JSON {@code devices.info} до перезаписи (может быть {@code null}/битым —
     *                         тогда «предыдущее» считается пустым, и все настройки — {@code FIRST_SEEN})
     * @param device           устройство (нужны номер и UUID для строки журнала)
     * @param current          текущий снимок «Настроек приложений» (после {@code sanitize})
     */
    @Transactional
    public void recordTransitions(String previousInfoJson, Device device, List<ApplicationSetting> current) {
        List<AppSettingsHistoryPolicy.Change> changes =
                AppSettingsHistoryPolicy.diff(parseSnapshot(previousInfoJson), current);
        if (changes.isEmpty()) {
            return;
        }

        LocalDateTime detectedAt = LocalDateTime.now();
        List<DeviceAppSettingsHistory> rows = new ArrayList<>(changes.size());
        for (AppSettingsHistoryPolicy.Change change : changes) {
            DeviceAppSettingsHistory row = new DeviceAppSettingsHistory();
            row.setDeviceNumber(device.getDeviceId());
            row.setDeviceId(device.getId());
            row.setPackageId(change.packageId());
            row.setName(change.name());
            row.setValue(change.value());
            row.setChangeType(change.changeType().name());
            row.setReportedAt(change.reportedAt());
            row.setDetectedAt(detectedAt);
            rows.add(row);
        }
        repository.saveAll(rows);
        log.info("App settings history: {} transition(s) recorded for deviceId={}",
                rows.size(), device.getDeviceId());

        maybeCreateAlerts(device, changes);
    }

    /**
     * Создаёт оповещения об изменениях настроек, если администратор включил эту политику
     * ({@code alerts.app.settings.enabled}, по умолчанию выключено).
     *
     * <p><b>Значения в текст НЕ попадают:</b> оповещение уходит во внешний канал (webhook/e-mail),
     * поэтому сообщение содержит только ключ настройки ({@code <packageId>.<имя>}) и тип перехода.
     * Полные значения видны в панели (история).
     *
     * <p>Число оповещений на один отчёт ограничено ({@link #MAX_ALERTS_PER_REPORT}).
     */
    private void maybeCreateAlerts(Device device, List<AppSettingsHistoryPolicy.Change> changes) {
        if (!alertSettingsService.isAppSettingsEnabled()) {
            return;
        }
        List<AppSettingsHistoryPolicy.Change> toAlert = AppSettingsHistoryPolicy.alertable(changes);
        if (toAlert.isEmpty()) {
            return;
        }

        int created = 0;
        for (AppSettingsHistoryPolicy.Change change : toAlert) {
            if (created >= MAX_ALERTS_PER_REPORT) {
                log.warn("App settings alerts capped at {} for deviceId={}",
                        MAX_ALERTS_PER_REPORT, device.getDeviceId());
                break;
            }
            Alert alert = new Alert();
            alert.setType(Alert.TYPE_APP_SETTING_CHANGED);
            alert.setSeverity(Alert.SEVERITY_INFO);
            alert.setDeviceId(device.getDeviceId());
            alert.setMessage(buildAlertMessage(change));
            alertService.create(alert);
            created++;
        }
    }

    /** Текст оповещения без значения настройки (только ключ и тип перехода — внешний канал). */
    private static String buildAlertMessage(AppSettingsHistoryPolicy.Change change) {
        String key = change.packageId() + "." + change.name();
        return change.changeType() == AppSettingsHistoryPolicy.ChangeType.REMOVED
                ? "Настройка удалена с устройства: " + key
                : "Настройка изменена на устройстве: " + key;
    }

    /**
     * Страница истории изменений устройства (новейшие первыми).
     *
     * @param packageId опциональный фильтр по пакету (вместе с {@code name})
     * @param name      опциональный фильтр по имени настройки
     */
    @Transactional(readOnly = true)
    public Page<AppSettingHistoryDto> page(String deviceNumber, String packageId, String name,
                                           int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        int safePage = Math.max(page, 0);
        Pageable pageable = PageRequest.of(safePage, safeSize);

        boolean byKey = packageId != null && !packageId.isBlank() && name != null && !name.isBlank();
        Page<DeviceAppSettingsHistory> result = byKey
                ? repository.findByDeviceNumberAndPackageIdAndNameOrderByDetectedAtDesc(
                        deviceNumber, packageId, name, pageable)
                : repository.findByDeviceNumberOrderByDetectedAtDesc(deviceNumber, pageable);
        return result.map(AppSettingsHistoryService::toDto);
    }

    private static AppSettingHistoryDto toDto(DeviceAppSettingsHistory row) {
        AppSettingHistoryDto dto = new AppSettingHistoryDto();
        dto.setId(row.getId());
        dto.setDeviceId(row.getDeviceNumber());
        dto.setPackageId(row.getPackageId());
        dto.setName(row.getName());
        dto.setValue(row.getValue());
        dto.setChangeType(row.getChangeType());
        dto.setReportedAt(row.getReportedAt());
        dto.setDetectedAt(row.getDetectedAt());
        return dto;
    }

    /** Разбор предыдущего снимка из {@code devices.info}; битый/пустой JSON — это «нет данных», не ошибка. */
    private static List<ApplicationSetting> parseSnapshot(String infoJson) {
        if (infoJson == null || infoJson.isBlank()) {
            return List.of();
        }
        try {
            DeviceInfo parsed = MAPPER.readValue(infoJson, DeviceInfo.class);
            if (parsed != null && parsed.getApplicationSettings() != null) {
                return parsed.getApplicationSettings();
            }
        } catch (JsonProcessingException e) {
            log.warn("Cannot parse previous device info snapshot for app settings history");
        }
        return List.of();
    }
}
