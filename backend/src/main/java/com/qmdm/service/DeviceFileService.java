package com.qmdm.service;

import com.qmdm.dto.artifact.DeviceFileListingDto;
import com.qmdm.dto.artifact.FileEntryDto;
import com.qmdm.dto.artifact.FileListingRequest;
import com.qmdm.model.DeviceFileListing;
import com.qmdm.repository.DeviceFileListingRepository;
import com.qmdm.repository.DeviceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

/**
 * Снимки каталогов устройств (B3): ответ на команду {@code LIST_FILES}.
 *
 * <p><b>Данные устройства недоверенные</b> ({@code 04-security-mdm.md} §2). Имена и пути
 * приходят из публичного контура и попадают в UI панели, поэтому количество записей
 * ограничено ({@link FileListingRequest#MAX_ENTRIES}), длина имени/пути ограничена,
 * управляющие символы удалены (риск XSS при выводе), а записи без пути отбрасываются —
 * по такому пути нельзя запросить файл.
 *
 * <p>Сервис <b>только сохраняет</b> присланное. Никаких операций с файловой системой
 * сервера здесь нет: путь с устройства — это путь НА УСТРОЙСТВЕ.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeviceFileService {

    /** Максимальная длина одного сегмента (имени) в снимке каталога. */
    private static final int MAX_NAME_LENGTH = 255;

    /** Максимальная длина пути записи. */
    private static final int MAX_PATH_LENGTH = 1024;

    private final DeviceFileListingRepository listingRepository;
    private final DeviceRepository deviceRepository;
    /** Живое обновление: панель должна увидеть «Содержимое каталога» без F5. */
    private final com.qmdm.event.DomainEventPublisher eventPublisher;

    /**
     * Сохраняет присланный устройством снимок каталога.
     *
     * @return число сохранённых записей (для лога сервера и ответа устройству)
     * @throws ResponseStatusException 403 для незарегистрированного устройства,
     *                                 400 при превышении лимита записей
     */
    @Transactional
    public int saveFromDevice(String number, FileListingRequest request) {
        deviceRepository.findByDeviceId(number)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Device is not registered: " + number));

        List<FileEntryDto> raw = request == null || request.getEntries() == null
                ? List.of() : request.getEntries();
        if (raw.size() > FileListingRequest.MAX_ENTRIES) {
            // Устройство прислало больше, чем разрешено: отклоняем целиком, а не «обрезаем
            // молча» — иначе панель показала бы неполный список как полный (04-security-mdm.md §2.3).
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File listing is too large");
        }

        List<DeviceFileListing.FileEntry> cleaned = new ArrayList<>();
        for (FileEntryDto entry : raw) {
            DeviceFileListing.FileEntry mapped = mapEntry(entry);
            if (mapped != null) {
                cleaned.add(mapped);
            }
        }

        DeviceFileListing listing = new DeviceFileListing();
        listing.setDeviceId(number);
        listing.setPath(normalizePath(request != null ? request.getPath() : null));
        listing.setEntries(cleaned);
        // Флаг «обрезано» уважаем, но если мы сами отбросили записи — тоже ставим true:
        // администратор не должен считать неполный список полным.
        listing.setTruncated(Boolean.TRUE.equals(request != null ? request.getTruncated() : null)
                || cleaned.size() < raw.size());
        listingRepository.save(listing);

        log.info("File listing saved: deviceId={} path={} entries={} (received {})",
                number, listing.getPath(), cleaned.size(), raw.size());
        // Событие «сигнал»: панель инвалидирует список снимков каталогов. Без него раздел
        // «Содержимое каталога» обновлялся бы только по F5.
        eventPublisher.fileListingSaved(number);
        return cleaned.size();
    }

    /** Снимки каталогов устройства (новейшие первыми). */
    @Transactional(readOnly = true)
    public List<DeviceFileListingDto> listByDevice(String deviceId) {
        return listingRepository.findByDeviceIdOrderByCreatedAtDesc(deviceId)
                .stream().map(this::toDto).toList();
    }

    private DeviceFileListingDto toDto(DeviceFileListing entity) {
        DeviceFileListingDto dto = new DeviceFileListingDto();
        dto.setId(entity.getId());
        dto.setDeviceId(entity.getDeviceId());
        dto.setPath(entity.getPath());
        dto.setTruncated(entity.getTruncated());
        dto.setCreatedAt(entity.getCreatedAt());
        List<FileEntryDto> entries = new ArrayList<>();
        if (entity.getEntries() != null) {
            for (DeviceFileListing.FileEntry entry : entity.getEntries()) {
                FileEntryDto dtoEntry = new FileEntryDto();
                dtoEntry.setName(entry.getName());
                dtoEntry.setPath(entry.getPath());
                dtoEntry.setDirectory(entry.getDirectory());
                dtoEntry.setSize(entry.getSize());
                dtoEntry.setLastModified(entry.getLastModified());
                dtoEntry.setReadable(entry.getReadable());
                entries.add(dtoEntry);
            }
        }
        dto.setEntries(entries);
        return dto;
    }

    /**
     * Очищает одну запись каталога. Возвращает {@code null}, если запись непригодна
     * (нет пути): без пути её нельзя использовать для {@code PULL_FILE}, а в UI она
     * выглядела бы как файл, который «не скачивается».
     */
    private DeviceFileListing.FileEntry mapEntry(FileEntryDto raw) {
        if (raw == null) return null;
        String path = normalizePath(raw.getPath());
        if (path == null) return null;

        DeviceFileListing.FileEntry entry = new DeviceFileListing.FileEntry();
        entry.setName(truncate(cleanText(raw.getName()), MAX_NAME_LENGTH));
        entry.setPath(truncate(path, MAX_PATH_LENGTH));
        entry.setDirectory(Boolean.TRUE.equals(raw.getDirectory()));
        entry.setSize(raw.getSize() != null && raw.getSize() >= 0 ? raw.getSize() : null);
        entry.setLastModified(raw.getLastModified());
        entry.setReadable(raw.getReadable() == null || Boolean.TRUE.equals(raw.getReadable()));
        return entry;
    }

    /**
     * Нормализует путь: убирает управляющие символы и хвостовые разделители.
     * {@code ..} внутри пути допустим: это путь НА устройстве, а не на сервере, и
     * раскрытие каталогов контролирует клиентский белый список.
     */
    private static String normalizePath(String path) {
        if (path == null || path.isBlank()) return null;
        String cleaned = cleanText(path).trim();
        while (cleaned.length() > 1 && cleaned.endsWith("/")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        return cleaned.isEmpty() ? null : cleaned;
    }

    /** Удаляет управляющие символы (в т.ч. перевод строки) — защита от порчи вывода в UI. */
    private static String cleanText(String value) {
        if (value == null) return null;
        return value.replaceAll("[\\p{Cntrl}]", "");
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }
}
