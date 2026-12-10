package com.qmdm.service;

import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.Command;
import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.model.DeviceArtifact;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceArtifactRepository;
import com.qmdm.repository.DeviceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты проверок удалённой поддержки (B3.2).
 *
 * <p><b>Почему эти тесты важнее «счастливого пути».</b> Ограничения B3 — не удобство, а
 * политика безопасности MDM:
 * <ul>
 *   <li>снимок экрана невозможен на Android ниже 11 (тихого способа нет) — команда не
 *       должна даже уйти на устройство;</li>
 *   <li>{@code disableScreenshots = true} — это <b>запрет администратора</b>, и он не должен
 *       обходиться из панели: иначе владелец устройства не может доверять настройке;</li>
 *   <li>белый список каталогов и запрет {@code ..} — иначе выгрузка файла превращается в
 *       чтение любых данных устройства по запросу из сети.</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class RemoteSupportServiceTest {

    @Mock private DeviceRepository deviceRepository;
    @Mock private ConfigurationRepository configurationRepository;
    @Mock private DeviceArtifactRepository artifactRepository;
    @Mock private DomainEventPublisher eventPublisher;

    private RemoteSupportService service;

    @BeforeEach
    void setUp() {
        service = new RemoteSupportService(deviceRepository, configurationRepository,
                artifactRepository, eventPublisher);
        // Имитируем GENERATED-идентификатор БД: без него возвращаемое значение «заявки»
        // осталось бы null и проверки не отражали бы реальное поведение.
        lenient().when(artifactRepository.save(any(DeviceArtifact.class))).thenAnswer(inv -> {
            DeviceArtifact entity = inv.getArgument(0);
            if (entity.getId() == null) {
                entity.setId(42L);
            }
            return entity;
        });
    }

    private Device device(String deviceId, Integer apiLevel, String configurationId) {
        Device d = new Device();
        d.setDeviceId(deviceId);
        d.setApiLevel(apiLevel);
        d.setConfigurationId(configurationId);
        return d;
    }

    private Configuration configuration(Boolean disableScreenshots) {
        Configuration c = new Configuration();
        c.setDisableScreenshots(disableScreenshots);
        return c;
    }

    // ==================== Снимок экрана ====================

    @Test
    @DisplayName("Снимок экрана на Android 10 (API 29) не создаётся вовсе (409)")
    void screenshotRejectedBelowApi30() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 29, null)));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.prepareRequest("dev1", Command.CommandType.REQUEST_SCREENSHOT,
                        null, "admin"));

        assertEquals(409, ex.getStatusCode().value());
        // Ключевое: команда не уйдёт на устройство — запись артефакта не создаётся.
        verify(artifactRepository, never()).save(any());
    }

    @Test
    @DisplayName("Неизвестная версия Android трактуется как «слишком старая» (409)")
    void screenshotRejectedWhenApiLevelUnknown() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", null, null)));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.prepareRequest("dev1", Command.CommandType.REQUEST_SCREENSHOT,
                        null, "admin"));

        assertEquals(409, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Снимок экрана при disableScreenshots=true отклоняется (403)")
    void screenshotRejectedWhenDisabledByConfiguration() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 30, "cfg1")));
        when(configurationRepository.findById("cfg1"))
                .thenReturn(Optional.of(configuration(true)));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.prepareRequest("dev1", Command.CommandType.REQUEST_SCREENSHOT,
                        null, "admin"));

        assertEquals(403, ex.getStatusCode().value());
        verify(artifactRepository, never()).save(any());
    }

    @Test
    @DisplayName("Android 11 без запрета: запрос создаётся, автор сохраняется")
    void screenshotAllowedOnApi30() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 30, "cfg1")));
        when(configurationRepository.findById("cfg1"))
                .thenReturn(Optional.of(configuration(false)));

        Long artifactId = service.prepareRequest("dev1",
                Command.CommandType.REQUEST_SCREENSHOT, null, "operator1");

        assertNotNull(artifactId);
        ArgumentCaptor<DeviceArtifact> captor = ArgumentCaptor.forClass(DeviceArtifact.class);
        verify(artifactRepository).save(captor.capture());
        DeviceArtifact saved = captor.getValue();
        assertEquals(DeviceArtifact.KIND_SCREENSHOT, saved.getKind());
        assertEquals(DeviceArtifact.STATUS_PENDING, saved.getStatus());
        assertEquals("operator1", saved.getCreatedBy());
        // Событие панели публикуется при создании записи — иначе «Полученные артефакты»
        // обновлялись бы только по F5 (см. дефект 2026-12-05).
        verify(eventPublisher).artifactCreated(artifactId, "dev1",
                DeviceArtifact.KIND_SCREENSHOT, "requested");
    }

    // ==================== Пути к файлам ====================

    @Test
    @DisplayName("Переход вверх «..» запрещён — иначе белый список обходится (400)")
    void rejectsParentTraversal() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 30, null)));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.prepareRequest("dev1", Command.CommandType.PULL_FILE,
                        "/sdcard/../data/system/users.xml", "admin"));

        assertEquals(400, ex.getStatusCode().value());
        verify(artifactRepository, never()).save(any());
    }

    @Test
    @DisplayName("Каталог вне белого списка отклоняется (400)")
    void rejectsPathOutsideWhitelist() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 30, null)));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.prepareRequest("dev1", Command.CommandType.PULL_FILE,
                        "/system/etc/hosts", "admin"));

        assertEquals(400, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Относительный путь отклоняется (400)")
    void rejectsRelativePath() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 30, null)));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.prepareRequest("dev1", Command.CommandType.LIST_FILES,
                        "sdcard/Download", "admin"));

        assertEquals(400, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Пустой путь отклоняется (400) — непонятно, что перечислять")
    void rejectsEmptyPath() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 30, null)));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.prepareRequest("dev1", Command.CommandType.LIST_FILES,
                        "   ", "admin"));

        assertEquals(400, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Управляющие символы вырезаются, путь нормализуется")
    void normalizesPath() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 30, null)));

        service.prepareRequest("dev1", Command.CommandType.PULL_FILE,
                "/sdcard/Download/\nfile\u0000.txt///", "admin");

        ArgumentCaptor<DeviceArtifact> captor = ArgumentCaptor.forClass(DeviceArtifact.class);
        verify(artifactRepository).save(captor.capture());
        // Имя для отображения берётся из нормализованного пути (без переводов строк).
        assertEquals("file.txt", captor.getValue().getOriginalName());
    }

    @Test
    @DisplayName("Произвольная команда не считается командой удалённой поддержки")
    void recognizesOnlyRemoteSupportCommands() {
        assertTrue(RemoteSupportService.isRemoteSupportCommand(
                Command.CommandType.REQUEST_SCREENSHOT));
        assertTrue(RemoteSupportService.isRemoteSupportCommand(Command.CommandType.LIST_FILES));
        assertTrue(RemoteSupportService.isRemoteSupportCommand(Command.CommandType.PULL_FILE));
        assertFalse(RemoteSupportService.isRemoteSupportCommand(Command.CommandType.REBOOT));
        assertFalse(RemoteSupportService.isRemoteSupportCommand(Command.CommandType.WIPE_DEVICE));
        assertFalse(RemoteSupportService.isRemoteSupportCommand(null));
    }

    @Test
    @DisplayName("Белый список: публичные каталоги разрешены, системные — нет")
    void whitelistMatchesPublicDirectoriesOnly() {
        assertTrue(RemoteSupportService.isAllowedDevicePath("/sdcard/Download/a.pdf"));
        assertTrue(RemoteSupportService.isAllowedDevicePath("/storage/emulated/0/Documents/a.pdf"));
        assertTrue(RemoteSupportService.isAllowedDevicePath("/data/local/tmp/a.log"));
        assertFalse(RemoteSupportService.isAllowedDevicePath("/data/data/com.bank/files/db"));
        assertFalse(RemoteSupportService.isAllowedDevicePath("/system/bin/sh"));
        assertFalse(RemoteSupportService.isAllowedDevicePath(null));
    }

    @Test
    @DisplayName("Параметры команды: artifactId есть всегда, path только для файловых команд")
    void buildsParametersPerCommandType() {
        Map<String, Object> screenshot = service.buildParameters(
                7L, Command.CommandType.REQUEST_SCREENSHOT, "/sdcard/ignored");
        assertEquals(7L, screenshot.get("artifactId"));
        assertFalse(screenshot.containsKey("path"), "снимку экрана путь не нужен");

        Map<String, Object> pull = service.buildParameters(
                8L, Command.CommandType.PULL_FILE, "/sdcard/Download/a.pdf");
        assertEquals(8L, pull.get("artifactId"));
        assertEquals("/sdcard/Download/a.pdf", pull.get("path"));
    }

    @Test
    @DisplayName("LIST_FILES: артефакт не создаётся — ответ придёт снимком каталога")
    void listFilesDoesNotCreateArtifact() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 30, null)));

        Long artifactId = service.prepareRequest("dev1", Command.CommandType.LIST_FILES,
                "/sdcard/Download", "operator1");

        // Ключевое: запись не создана, иначе в списке артефактов навсегда висел бы
        // PENDING, который никто не закроет (ответ идёт в device_file_listings).
        assertNull(artifactId);
        verify(artifactRepository, never()).save(any());
        verify(eventPublisher, never()).artifactCreated(any(), any(), any(), any());
    }

    @Test
    @DisplayName("LIST_FILES: путь всё равно проверяется — белый список не обходится")
    void listFilesStillValidatesPath() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 30, null)));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.prepareRequest("dev1", Command.CommandType.LIST_FILES,
                        "/system/etc", "admin"));

        assertEquals(400, ex.getStatusCode().value());
        verify(artifactRepository, never()).save(any());
    }

    @Test
    @DisplayName("Параметры LIST_FILES: без artifactId, но с путём")
    void listFilesParametersHaveNoArtifactId() {
        Map<String, Object> params = service.buildParameters(
                null, Command.CommandType.LIST_FILES, "/sdcard/Download");

        assertFalse(params.containsKey("artifactId"),
                "у LIST_FILES записи артефакта нет — null в параметрах выглядел бы как сбой");
        assertEquals("/sdcard/Download", params.get("path"));
    }

    @Test
    @DisplayName("PULL_FILE: запись создаётся — ответ придёт артефактом")
    void pullFileCreatesArtifact() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 30, null)));

        Long artifactId = service.prepareRequest("dev1", Command.CommandType.PULL_FILE,
                "/sdcard/Download/report.pdf", "operator1");

        assertNotNull(artifactId);
        ArgumentCaptor<DeviceArtifact> captor = ArgumentCaptor.forClass(DeviceArtifact.class);
        verify(artifactRepository).save(captor.capture());
        assertEquals(DeviceArtifact.KIND_PULLED_FILE, captor.getValue().getKind());
        assertEquals("report.pdf", captor.getValue().getOriginalName());
    }

    @Test
    @DisplayName("Устройство не найдено: 404, запись не создаётся")
    void rejectsUnknownDevice() {
        when(deviceRepository.findByDeviceId("nope")).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.prepareRequest("nope", Command.CommandType.REQUEST_SCREENSHOT,
                        null, "admin"));

        assertEquals(404, ex.getStatusCode().value());
        verify(artifactRepository, never()).save(any());
    }
}
