package com.qmdm.service;

import com.qmdm.dto.app.AppEntryDto;
import com.qmdm.dto.app.AppInventoryRequest;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.Device;
import com.qmdm.model.DeviceAppInventory;
import com.qmdm.repository.DeviceAppInventoryRepository;
import com.qmdm.repository.DeviceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты сервиса инвентаря приложений устройства (V41).
 *
 * <p><b>Что защищают тесты.</b> Список приложений формирует устройство, и его значения
 * попадают в UI панели, а затем — в импорт приложений в конфигурацию. Значит, это
 * недоверенный ввод: управляющие символы должны вырезаться, записи с непригодным
 * идентификатором пакета — отбрасываться (иначе «приложение», которое нельзя импортировать),
 * а превышение лимита — отклоняться целиком, а не обрезаться молча
 * ({@code 04-security-mdm.md} §2.3, §2.6).
 */
@ExtendWith(MockitoExtension.class)
class DeviceAppServiceTest {

    @Mock private DeviceAppInventoryRepository inventoryRepository;
    @Mock private DeviceRepository deviceRepository;
    @Mock private DomainEventPublisher eventPublisher;

    private DeviceAppService service;

    @BeforeEach
    void setUp() {
        service = new DeviceAppService(inventoryRepository, deviceRepository, eventPublisher);
        lenient().when(inventoryRepository.save(any(DeviceAppInventory.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private AppEntryDto entry(String pkg, String name, Boolean system) {
        AppEntryDto dto = new AppEntryDto();
        dto.setPkg(pkg);
        dto.setName(name);
        dto.setVersion("1.0");
        dto.setSystem(system);
        dto.setEnabled(true);
        return dto;
    }

    private AppInventoryRequest request(List<AppEntryDto> entries) {
        AppInventoryRequest request = new AppInventoryRequest();
        request.setEntries(entries);
        return request;
    }

    @Test
    @DisplayName("Незарегистрированное устройство: инвентарь отклоняется (403)")
    void rejectsUnknownDevice() {
        when(deviceRepository.findByDeviceId("unknown")).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.saveFromDevice("unknown",
                        request(List.of(entry("com.ok.app", "Ok", true)))));

        assertEquals(403, ex.getStatusCode().value());
        verify(inventoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Записи с некорректным пакетом отбрасываются (их нельзя импортировать)")
    void dropsEntriesWithoutValidPackage() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));
        List<AppEntryDto> entries = new ArrayList<>();
        entries.add(entry("com.ok.app", "Ok", true));
        entries.add(entry(null, "NoPkg", true));
        entries.add(entry("   ", "Blank", true));
        entries.add(entry("nodots", "Single", true));
        entries.add(entry("not a package!", "Spaces", true));

        int saved = service.saveFromDevice("dev1", request(entries));

        assertEquals(1, saved, "сохранена только запись с пригодным пакетом");
        ArgumentCaptor<DeviceAppInventory> captor =
                ArgumentCaptor.forClass(DeviceAppInventory.class);
        verify(inventoryRepository).save(captor.capture());
        assertEquals(1, captor.getValue().getEntries().size());
        // Отброшенные записи означают неполный список: UI обязан это показать.
        assertTrue(captor.getValue().getTruncated());
    }

    @Test
    @DisplayName("Управляющие символы в имени и версии вырезаются (защита вывода в UI)")
    void stripsControlCharacters() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));
        AppEntryDto bad = entry("com.evil.app", "evil\u0000name\n", true);
        bad.setVersion("1.0\r\n2");

        service.saveFromDevice("dev1", request(List.of(bad)));

        ArgumentCaptor<DeviceAppInventory> captor =
                ArgumentCaptor.forClass(DeviceAppInventory.class);
        verify(inventoryRepository).save(captor.capture());
        DeviceAppInventory.AppEntry saved = captor.getValue().getEntries().get(0);
        assertEquals("evilname", saved.getName());
        assertEquals("1.02", saved.getVersion());
    }

    @Test
    @DisplayName("Превышение лимита записей отклоняется целиком, а не обрезается (400)")
    void rejectsOversizedInventory() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));
        List<AppEntryDto> entries = new ArrayList<>();
        for (int i = 0; i <= AppInventoryRequest.MAX_ENTRIES; i++) {
            entries.add(entry("com.p" + i + ".app", "App" + i, false));
        }

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.saveFromDevice("dev1", request(entries)));

        assertEquals(400, ex.getStatusCode().value());
        verify(inventoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("Пустой список — не ошибка: устройство могло не вернуть приложений")
    void acceptsEmptyInventory() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));

        int saved = service.saveFromDevice("dev1", request(List.of()));

        assertEquals(0, saved);
        ArgumentCaptor<DeviceAppInventory> captor =
                ArgumentCaptor.forClass(DeviceAppInventory.class);
        verify(inventoryRepository).save(captor.capture());
        // «Обрезано» ставит только клиент: пустой ответ устройства не подделываем.
        assertEquals(Boolean.FALSE, captor.getValue().getTruncated());
    }

    @Test
    @DisplayName("truncated от устройства сохраняется; system/enabled нормализуются")
    void normalizesFlagsAndKeepsTruncated() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));
        AppInventoryRequest request = request(List.of(entry("com.ok.app", "Ok", null)));
        request.setTruncated(true);

        service.saveFromDevice("dev1", request);

        ArgumentCaptor<DeviceAppInventory> captor =
                ArgumentCaptor.forClass(DeviceAppInventory.class);
        verify(inventoryRepository).save(captor.capture());
        assertEquals(Boolean.TRUE, captor.getValue().getTruncated());
        DeviceAppInventory.AppEntry saved = captor.getValue().getEntries().get(0);
        assertEquals("com.ok.app", saved.getPkg());
        // null system -> false (не системное), enabled по умолчанию true.
        assertEquals(Boolean.FALSE, saved.getSystem());
        assertEquals(Boolean.TRUE, saved.getEnabled());
    }
}
