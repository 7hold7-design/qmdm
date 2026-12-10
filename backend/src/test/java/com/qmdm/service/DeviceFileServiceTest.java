package com.qmdm.service;

import com.qmdm.dto.artifact.FileEntryDto;
import com.qmdm.dto.artifact.FileListingRequest;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.Device;
import com.qmdm.model.DeviceFileListing;
import com.qmdm.repository.DeviceFileListingRepository;
import com.qmdm.repository.DeviceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты сервиса снимков каталогов (B3).
 *
 * <p><b>Что защищают тесты.</b> Список файлов формирует устройство, и его значения
 * попадают в UI панели и обратно в команду {@code PULL_FILE}. Значит, это недоверенный
 * ввод: управляющие символы должны вырезаться (иначе разметка/переносы в интерфейсе),
 * пустой путь — отбрасываться (иначе «файл, который не скачивается»), а превышение
 * лимита — отклоняться целиком, а не обрезаться молча
 * ({@code 04-security-mdm.md} §2.3, §2.6).
 */
@ExtendWith(MockitoExtension.class)
class DeviceFileServiceTest {

    @Mock private DeviceFileListingRepository listingRepository;
    @Mock private DeviceRepository deviceRepository;
    @Mock private DomainEventPublisher eventPublisher;

    private DeviceFileService service;

    @BeforeEach
    void setUp() {
        service = new DeviceFileService(listingRepository, deviceRepository, eventPublisher);
        lenient().when(listingRepository.save(any(DeviceFileListing.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private FileEntryDto entry(String name, String path) {
        FileEntryDto dto = new FileEntryDto();
        dto.setName(name);
        dto.setPath(path);
        dto.setDirectory(false);
        dto.setSize(100L);
        return dto;
    }

    private FileListingRequest request(List<FileEntryDto> entries, String path) {
        FileListingRequest request = new FileListingRequest();
        request.setPath(path);
        request.setEntries(entries);
        return request;
    }

    @Test
    @DisplayName("Незарегистрированное устройство: снимок каталога отклоняется (403)")
    void rejectsUnknownDevice() {
        when(deviceRepository.findByDeviceId("unknown")).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.saveFromDevice("unknown",
                        request(List.of(entry("a.txt", "/sdcard/a.txt")), "/sdcard")));

        assertEquals(HttpStatus.FORBIDDEN, HttpStatus.valueOf(ex.getStatusCode().value()));
        verify(listingRepository, never()).save(any());
    }

    @Test
    @DisplayName("Записи без пути отбрасываются (по ним нельзя запросить файл)")
    void dropsEntriesWithoutPath() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));
        List<FileEntryDto> entries = new ArrayList<>();
        entries.add(entry("ok.txt", "/sdcard/ok.txt"));
        entries.add(entry("broken.txt", null));
        entries.add(entry("blank.txt", "   "));

        int saved = service.saveFromDevice("dev1", request(entries, "/sdcard"));

        assertEquals(1, saved, "сохранена только запись с пригодным путём");
        ArgumentCaptor<DeviceFileListing> captor =
                ArgumentCaptor.forClass(DeviceFileListing.class);
        verify(listingRepository).save(captor.capture());
        assertEquals(1, captor.getValue().getEntries().size());
        // Отброшенные записи означают неполный список: UI обязан это показать.
        assertTrue(captor.getValue().getTruncated());
    }

    @Test
    @DisplayName("Управляющие символы в имени и пути вырезаются (защита от порчи вывода в UI)")
    void stripsControlCharacters() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));
        List<FileEntryDto> entries = List.of(
                entry("evil\u0000name\n.txt", "/sdcard/evil\r\n.txt"));

        service.saveFromDevice("dev1", request(entries, "/sdcard"));

        ArgumentCaptor<DeviceFileListing> captor =
                ArgumentCaptor.forClass(DeviceFileListing.class);
        verify(listingRepository).save(captor.capture());
        DeviceFileListing.FileEntry saved = captor.getValue().getEntries().get(0);
        assertEquals("evilname.txt", saved.getName());
        assertEquals("/sdcard/evil.txt", saved.getPath());
    }

    @Test
    @DisplayName("Превышение лимита записей отклоняется целиком, а не обрезается (400)")
    void rejectsOversizedListing() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));
        List<FileEntryDto> entries = new ArrayList<>();
        for (int i = 0; i <= FileListingRequest.MAX_ENTRIES; i++) {
            entries.add(entry("f" + i + ".txt", "/sdcard/f" + i + ".txt"));
        }

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.saveFromDevice("dev1", request(entries, "/sdcard")));

        assertEquals(400, ex.getStatusCode().value());
        verify(listingRepository, never()).save(any());
    }

    @Test
    @DisplayName("Пустой список — не ошибка: устройство могло прислать пустой каталог")
    void acceptsEmptyListing() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));

        int saved = service.saveFromDevice("dev1", request(List.of(), "/sdcard/empty"));

        assertEquals(0, saved);
        ArgumentCaptor<DeviceFileListing> captor =
                ArgumentCaptor.forClass(DeviceFileListing.class);
        verify(listingRepository).save(captor.capture());
        assertEquals("/sdcard/empty", captor.getValue().getPath());
        // «Обрезано» ставит только клиент: пустой ответ устройства не подделываем.
        assertEquals(Boolean.FALSE, captor.getValue().getTruncated());
    }

    @Test
    @DisplayName("Хвостовой разделитель в запрошенном каталоге нормализуется")
    void normalizesRequestedPath() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));

        service.saveFromDevice("dev1", request(List.of(), "/sdcard/DCIM///"));

        ArgumentCaptor<DeviceFileListing> captor =
                ArgumentCaptor.forClass(DeviceFileListing.class);
        verify(listingRepository).save(captor.capture());
        assertEquals("/sdcard/DCIM", captor.getValue().getPath());
    }

    @Test
    @DisplayName("Флаг truncated от устройства сохраняется как есть")
    void keepsDeviceTruncatedFlag() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));
        FileListingRequest request = request(List.of(entry("a.txt", "/sdcard/a.txt")), "/sdcard");
        request.setTruncated(true);

        service.saveFromDevice("dev1", request);

        ArgumentCaptor<DeviceFileListing> captor =
                ArgumentCaptor.forClass(DeviceFileListing.class);
        verify(listingRepository).save(captor.capture());
        assertEquals(Boolean.TRUE, captor.getValue().getTruncated());
    }

    @Test
    @DisplayName("Отрицательный размер не сохраняется (мусор от устройства)")
    void ignoresNegativeSize() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));
        FileEntryDto bad = entry("a.txt", "/sdcard/a.txt");
        bad.setSize(-5L);

        service.saveFromDevice("dev1", request(List.of(bad), "/sdcard"));

        ArgumentCaptor<DeviceFileListing> captor =
                ArgumentCaptor.forClass(DeviceFileListing.class);
        verify(listingRepository).save(captor.capture());
        assertNull(captor.getValue().getEntries().get(0).getSize());
    }

    @Test
    @DisplayName("Сохранённый снимок каталога публикует событие file.listing (панель без F5)")
    void publishesEventOnSave() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));

        service.saveFromDevice("dev1", request(List.of(entry("a.txt", "/sdcard/a.txt")), "/sdcard"));

        verify(eventPublisher).fileListingSaved("dev1");
    }

    @Test
    @DisplayName("Отклонённый снимок каталога событие не публикует (панель не дёргается зря)")
    void doesNotPublishOnRejection() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));
        List<FileEntryDto> tooMany = new ArrayList<>();
        for (int i = 0; i <= FileListingRequest.MAX_ENTRIES; i++) {
            tooMany.add(entry("f" + i + ".txt", "/sdcard/f" + i + ".txt"));
        }

        assertThrows(ResponseStatusException.class,
                () -> service.saveFromDevice("dev1", request(tooMany, "/sdcard")));

        verify(eventPublisher, never()).fileListingSaved(any());
    }
}
