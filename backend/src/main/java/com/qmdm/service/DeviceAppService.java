package com.qmdm.service;

import com.qmdm.dto.app.AppEntryDto;
import com.qmdm.dto.app.AppInventoryRequest;
import com.qmdm.dto.app.DeviceAppInventoryDto;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.DeviceAppInventory;
import com.qmdm.repository.DeviceAppInventoryRepository;
import com.qmdm.repository.DeviceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Инвентарь приложений устройства: ответ на команду {@code SCAN_APPS} (V41).
 *
 * <p><b>Данные устройства недоверенные</b> ({@code 04-security-mdm.md} §2). Имена, версии и
 * идентификаторы пакетов приходят из публичного контура и попадают в UI панели, поэтому
 * количество записей ограничено ({@link AppInventoryRequest#MAX_ENTRIES}), длина строк
 * ограничена, управляющие символы удалены (риск XSS при выводе), а записи с непригодным
 * идентификатором пакета отбрасываются — по такому пакету нельзя ни импортировать
 * приложение, ни привязать его к конфигурации.
 *
 * <p>Сервис <b>только сохраняет</b> присланное. Операций с файловой системой или
 * установкой приложений на сервере нет: инвентарь — это «навигационный кэш» для выбора.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeviceAppService {

    /** Максимальная длина идентификатора пакета. */
    private static final int MAX_PKG_LENGTH = 255;

    /** Максимальная длина отображаемого имени. */
    private static final int MAX_NAME_LENGTH = 255;

    /** Максимальная длина версии. */
    private static final int MAX_VERSION_LENGTH = 128;

    /**
     * Шаблон идентификатора пакета: минимум два сегмента, латиница/цифры/подчёркивание.
     * Допускаем заглавные буквы (некоторые вендорские пакеты их содержат), но не пробелы и
     * не управляющие символы.
     */
    private static final Pattern PACKAGE_PATTERN =
            Pattern.compile("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$");

    private final DeviceAppInventoryRepository inventoryRepository;
    private final DeviceRepository deviceRepository;
    private final DomainEventPublisher eventPublisher;

    /**
     * Сохраняет присланный устройством снимок списка приложений.
     *
     * @return число сохранённых записей (для лога сервера и ответа устройству)
     * @throws ResponseStatusException 403 для незарегистрированного устройства,
     *                                 400 при превышении лимита записей
     */
    @Transactional
    public int saveFromDevice(String number, AppInventoryRequest request) {
        deviceRepository.findByDeviceId(number)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Device is not registered: " + number));

        List<AppEntryDto> raw = request == null || request.getEntries() == null
                ? List.of() : request.getEntries();
        if (raw.size() > AppInventoryRequest.MAX_ENTRIES) {
            // Устройство прислало больше, чем разрешено: отклоняем целиком, а не «обрезаем
            // молча» — иначе панель показала бы неполный список как полный (04-security-mdm.md §2.3).
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "App inventory is too large");
        }

        List<DeviceAppInventory.AppEntry> cleaned = new ArrayList<>();
        for (AppEntryDto entry : raw) {
            DeviceAppInventory.AppEntry mapped = mapEntry(entry);
            if (mapped != null) {
                cleaned.add(mapped);
            }
        }

        DeviceAppInventory inventory = new DeviceAppInventory();
        inventory.setDeviceId(number);
        inventory.setEntries(cleaned);
        // Флаг «обрезано» уважаем, но если мы сами отбросили записи — тоже ставим true:
        // администратор не должен считать неполный список полным.
        inventory.setTruncated(Boolean.TRUE.equals(request != null ? request.getTruncated() : null)
                || cleaned.size() < raw.size());
        inventoryRepository.save(inventory);

        // Панель узнаёт о новом снимке сразу (SSE `device.updated`), без опроса.
        eventPublisher.deviceUpdated(number);

        log.info("App inventory saved: deviceId={} entries={} (received {})",
                number, cleaned.size(), raw.size());
        return cleaned.size();
    }

    /** Снимки инвентаря приложений устройства (новейшие первыми). */
    @Transactional(readOnly = true)
    public List<DeviceAppInventoryDto> listByDevice(String deviceId) {
        return inventoryRepository.findByDeviceIdOrderByCreatedAtDesc(deviceId)
                .stream().map(this::toDto).toList();
    }

    private DeviceAppInventoryDto toDto(DeviceAppInventory entity) {
        DeviceAppInventoryDto dto = new DeviceAppInventoryDto();
        dto.setId(entity.getId());
        dto.setDeviceId(entity.getDeviceId());
        dto.setTruncated(entity.getTruncated());
        dto.setCreatedAt(entity.getCreatedAt());
        List<AppEntryDto> entries = new ArrayList<>();
        if (entity.getEntries() != null) {
            for (DeviceAppInventory.AppEntry entry : entity.getEntries()) {
                AppEntryDto dtoEntry = new AppEntryDto();
                dtoEntry.setPkg(entry.getPkg());
                dtoEntry.setName(entry.getName());
                dtoEntry.setVersion(entry.getVersion());
                dtoEntry.setSystem(entry.getSystem());
                dtoEntry.setEnabled(entry.getEnabled());
                entries.add(dtoEntry);
            }
        }
        dto.setEntries(entries);
        return dto;
    }

    /**
     * Очищает одну запись инвентаря. Возвращает {@code null}, если запись непригодна
     * (нет корректного идентификатора пакета): такую запись нельзя импортировать.
     */
    private DeviceAppInventory.AppEntry mapEntry(AppEntryDto raw) {
        if (raw == null) {
            return null;
        }
        String pkg = normalizePackage(raw.getPkg());
        if (pkg == null) {
            return null;
        }
        DeviceAppInventory.AppEntry entry = new DeviceAppInventory.AppEntry();
        entry.setPkg(pkg);
        entry.setName(truncate(cleanText(raw.getName()), MAX_NAME_LENGTH));
        entry.setVersion(truncate(cleanText(raw.getVersion()), MAX_VERSION_LENGTH));
        entry.setSystem(Boolean.TRUE.equals(raw.getSystem()));
        entry.setEnabled(raw.getEnabled() == null || Boolean.TRUE.equals(raw.getEnabled()));
        return entry;
    }

    /** Нормализует идентификатор пакета: без управляющих символов и обязан шаблону. */
    private static String normalizePackage(String pkg) {
        String value = cleanText(pkg);
        if (value == null) {
            return null;
        }
        value = value.trim();
        if (value.isEmpty() || value.length() > MAX_PKG_LENGTH
                || !PACKAGE_PATTERN.matcher(value).matches()) {
            return null;
        }
        return value;
    }

    /** Удаляет управляющие символы (в т.ч. перевод строки) — защита от порчи вывода в UI. */
    private static String cleanText(String value) {
        if (value == null) {
            return null;
        }
        return value.replaceAll("[\\p{Cntrl}]", "");
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
