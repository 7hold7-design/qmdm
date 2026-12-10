package com.qmdm.service;

import com.qmdm.dto.artifact.ArtifactDeclareRequest;
import com.qmdm.dto.artifact.ArtifactDeclareResponse;
import com.qmdm.dto.artifact.DeviceArtifactDto;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.Device;
import com.qmdm.model.DeviceArtifact;
import com.qmdm.repository.DeviceArtifactRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.service.artifact.ArtifactStorage;
import com.qmdm.service.artifact.ArtifactUploadTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты сервиса артефактов (B3).
 *
 * <p><b>Что защищают тесты.</b> Канал приёма содержимого — самая чувствительная часть B3:
 * там нет HMAC-подписи (бинарное тело), и вся авторизация держится на одноразовом токене.
 * Тесты фиксируют: незарегистрированному устройству токен не выдаётся, превышение лимита
 * отвергается, а несовпадение SHA-256 не приводит к появлению «готового» артефакта
 * ({@code 04-security-mdm.md} §2, §5.5).
 */
@ExtendWith(MockitoExtension.class)
class ArtifactServiceTest {

    @Mock private DeviceArtifactRepository artifactRepository;
    @Mock private DeviceRepository deviceRepository;
    @Mock private ArtifactStorage storage;
    @Mock private ArtifactSettingsService settingsService;
    @Mock private DomainEventPublisher eventPublisher;
    @Mock private com.qmdm.config.MdmMetrics metrics;

    private ArtifactUploadTokenService tokenService;
    private ArtifactService service;

    @BeforeEach
    void setUp() {
        tokenService = new ArtifactUploadTokenService();
        org.springframework.test.util.ReflectionTestUtils.setField(tokenService, "tokenTtlMs", 300_000L);
        service = new ArtifactService(artifactRepository, deviceRepository, storage,
                tokenService, settingsService, eventPublisher, metrics);
        lenient().when(settingsService.getMaxFileBytes()).thenReturn(25L * 1024 * 1024);
        lenient().when(artifactRepository.save(any(DeviceArtifact.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private ArtifactDeclareRequest declareRequest(String kind, long size, String sha256) {
        ArtifactDeclareRequest request = new ArtifactDeclareRequest();
        request.setKind(kind);
        request.setSizeBytes(size);
        request.setSha256(sha256);
        request.setOriginalName("screenshot.png");
        request.setMime("image/png");
        return request;
    }

    private static String sha256Of(String value) {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            return java.util.HexFormat.of().formatHex(
                    digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("artifactId из тела: запись панели переиспользуется, автор сохраняется")
    void declareReusesPendingArtifactByArtifactId() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));

        DeviceArtifact pending = new DeviceArtifact();
        pending.setId(77L);
        pending.setDeviceId("dev1");
        pending.setStatus(DeviceArtifact.STATUS_PENDING);
        pending.setCreatedBy("operator1");
        when(artifactRepository.findById(77L)).thenReturn(Optional.of(pending));

        ArtifactDeclareRequest request = declareRequest("SCREENSHOT", 1024, sha256Of("a"));
        request.setArtifactId(77L);

        ArtifactDeclareResponse response = service.declare("dev1", request);

        // Главное: вернулся ТОТ ЖЕ id, второй строки не появилось — значит в карточке
        // устройства не будет «вечного PENDING» рядом с готовым артефактом.
        assertEquals(77L, response.getArtifactId());
        assertEquals("operator1", pending.getCreatedBy());
        assertEquals(DeviceArtifact.STATUS_PENDING, pending.getStatus());
        assertNotNull(pending.getUploadTokenHash());
    }

    @Test
    @DisplayName("artifactId чужого устройства игнорируется: запись не переиспользуется (403-безопасно)")
    void declareIgnoresForeignKeyArtifactId() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));

        DeviceArtifact foreign = new DeviceArtifact();
        foreign.setId(88L);
        foreign.setDeviceId("dev2");
        foreign.setStatus(DeviceArtifact.STATUS_PENDING);
        when(artifactRepository.findById(88L)).thenReturn(Optional.of(foreign));

        ArtifactDeclareRequest request = declareRequest("SCREENSHOT", 1024, sha256Of("a"));
        request.setArtifactId(88L);

        service.declare("dev1", request);

        // Чужая запись не тронута: у неё нет ни токена, ни изменённого статуса.
        assertNull(foreign.getUploadTokenHash());
        assertEquals(DeviceArtifact.STATUS_PENDING, foreign.getStatus());
    }

    @Test
    @DisplayName("Уже полученный артефакт повторной заявкой не перезаписывается")
    void declareDoesNotReuseReadyArtifact() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));

        DeviceArtifact ready = new DeviceArtifact();
        ready.setId(99L);
        ready.setDeviceId("dev1");
        ready.setStatus(DeviceArtifact.STATUS_READY);
        ready.setStorageKey("abc");
        when(artifactRepository.findById(99L)).thenReturn(Optional.of(ready));

        ArtifactDeclareRequest request = declareRequest("SCREENSHOT", 1024, sha256Of("a"));
        request.setArtifactId(99L);

        ArtifactDeclareResponse response = service.declare("dev1", request);

        // Готовый снимок экрана подменить нельзя — будет отдельная запись.
        assertNotEquals(99L, response.getArtifactId());
        assertEquals("abc", ready.getStorageKey());
        assertEquals(DeviceArtifact.STATUS_READY, ready.getStatus());
    }

    @Test
    @DisplayName("Заявка незарегистрированного устройства отклоняется (403)")
    void declarerejectsUnknownDevice() {
        when(deviceRepository.findByDeviceId("unknown")).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.declare("unknown", declareRequest("SCREENSHOT", 1024, sha256Of("a"))));

        assertEquals(HttpStatus.FORBIDDEN, HttpStatus.valueOf(ex.getStatusCode().value()));
        verify(artifactRepository, never()).save(any());
    }

    @Test
    @DisplayName("Неизвестный тип артефакта отклоняется (400)")
    void declareRejectsUnknownKind() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.declare("dev1", declareRequest("VIDEO", 1024, sha256Of("a"))));

        assertEquals(400, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Превышение лимита размера отвергается ДО приёма тела (400)")
    void declareRejectsOversizedArtifact() throws Exception {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));
        when(settingsService.getMaxFileBytes()).thenReturn(1024L);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.declare("dev1", declareRequest("SCREENSHOT", 2048, sha256Of("a"))));

        assertEquals(400, ex.getStatusCode().value());
        verify(storage, never()).store(anyString(), any());
    }

    @Test
    @DisplayName("Успешная заявка: токен выдаётся, в БД сохраняется только его хеш")
    void declareStoresOnlyTokenHash() {
        when(deviceRepository.findByDeviceId("dev1")).thenReturn(Optional.of(new Device()));

        ArtifactDeclareResponse response = service.declare("dev1",
                declareRequest("SCREENSHOT", 1024, sha256Of("a")));

        assertNotNull(response.getUploadToken());
        assertTrue(response.getExpiresAt() > System.currentTimeMillis());

        ArgumentCaptor<DeviceArtifact> captor = ArgumentCaptor.forClass(DeviceArtifact.class);
        verify(artifactRepository).save(captor.capture());
        DeviceArtifact saved = captor.getValue();

        // Главное: сам токен в БД НЕ попадает — только его хеш (иначе таблица = архив ключей).
        assertNotEquals(response.getUploadToken(), saved.getUploadTokenHash());
        assertEquals(tokenService.hash(response.getUploadToken()), saved.getUploadTokenHash());
        assertEquals(DeviceArtifact.STATUS_PENDING, saved.getStatus());
    }

    @Test
    @DisplayName("Неизвестный токен выгрузки отвергается (401)")
    void uploadRejectsUnknownToken() {
        when(artifactRepository.findByUploadTokenHash(anyString())).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.storeUpload("bad-token",
                        new java.io.ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8))));

        assertEquals(401, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Истёкший токен отвергается (401) — окно выгрузки ограничено")
    void uploadRejectsExpiredToken() {
        String token = tokenService.generateToken();
        DeviceArtifact artifact = new DeviceArtifact();
        artifact.setId(1L);
        artifact.setDeviceId("dev1");
        artifact.setStatus(DeviceArtifact.STATUS_PENDING);
        artifact.setUploadTokenHash(tokenService.hash(token));
        artifact.setTokenExpiresAt(java.time.LocalDateTime.now().minusMinutes(1));
        when(artifactRepository.findByUploadTokenHash(anyString())).thenReturn(Optional.of(artifact));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.storeUpload(token,
                        new java.io.ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8))));

        assertEquals(401, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Несовпадение SHA-256: содержимое НЕ сохраняется (400)")
    void uploadRejectsChecksumMismatch() throws Exception {
        String token = tokenService.generateToken();
        DeviceArtifact artifact = new DeviceArtifact();
        artifact.setId(7L);
        artifact.setDeviceId("dev1");
        artifact.setKind(DeviceArtifact.KIND_SCREENSHOT);
        artifact.setStatus(DeviceArtifact.STATUS_PENDING);
        artifact.setSha256(sha256Of("expected-content"));
        artifact.setUploadTokenHash(tokenService.hash(token));
        artifact.setTokenExpiresAt(java.time.LocalDateTime.now().plusMinutes(5));
        when(artifactRepository.findByUploadTokenHash(anyString())).thenReturn(Optional.of(artifact));
        when(storage.root()).thenReturn(
                new java.io.File(System.getProperty("java.io.tmpdir")).toPath());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.storeUpload(token,
                        new java.io.ByteArrayInputStream("tampered".getBytes(StandardCharsets.UTF_8))));

        assertEquals(400, ex.getStatusCode().value());
        // Ключевое: подменённый файл не попадает в хранилище и запись не становится READY.
        verify(storage, never()).store(anyString(), any());
        assertEquals(DeviceArtifact.STATUS_PENDING, artifact.getStatus());
    }

    @Test
    @DisplayName("Совпал SHA-256: содержимое сохраняется, запись становится READY, токен гасится")
    void uploadStoresWhenChecksumMatches() throws Exception {
        String content = "screenshot-bytes";
        String token = tokenService.generateToken();
        DeviceArtifact artifact = new DeviceArtifact();
        artifact.setId(9L);
        artifact.setDeviceId("dev1");
        artifact.setKind(DeviceArtifact.KIND_SCREENSHOT);
        artifact.setStatus(DeviceArtifact.STATUS_PENDING);
        artifact.setSha256(sha256Of(content));
        artifact.setUploadTokenHash(tokenService.hash(token));
        artifact.setTokenExpiresAt(java.time.LocalDateTime.now().plusMinutes(5));
        when(artifactRepository.findByUploadTokenHash(anyString())).thenReturn(Optional.of(artifact));
        when(storage.root()).thenReturn(
                new java.io.File(System.getProperty("java.io.tmpdir")).toPath());

        service.storeUpload(token,
                new java.io.ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));

        verify(storage).store(anyString(), any());
        assertEquals(DeviceArtifact.STATUS_READY, artifact.getStatus());
        // Токен одноразовый: после успеха его хеш обнуляется, повтор невозможен.
        org.junit.jupiter.api.Assertions.assertNull(artifact.getUploadTokenHash());
        assertNotNull(artifact.getUploadedAt());
    }

    @Test
    @DisplayName("Отчёт о сбое от чужого устройства отклоняется (403)")
    void reportStatusRejectsForeignDevice() {
        DeviceArtifact artifact = new DeviceArtifact();
        artifact.setId(5L);
        artifact.setDeviceId("owner-device");
        artifact.setStatus(DeviceArtifact.STATUS_PENDING);
        when(artifactRepository.findById(5L)).thenReturn(Optional.of(artifact));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.reportStatus("other-device", 5L, "FAILED", "boom"));

        assertEquals(403, ex.getStatusCode().value());
        assertEquals(DeviceArtifact.STATUS_PENDING, artifact.getStatus());
    }

    @Test
    @DisplayName("Отчёт о сбое помечает артефакт FAILED и сохраняет причину")
    void reportStatusMarksFailed() {
        DeviceArtifact artifact = new DeviceArtifact();
        artifact.setId(6L);
        artifact.setDeviceId("dev1");
        artifact.setKind(DeviceArtifact.KIND_SCREENSHOT);
        artifact.setStatus(DeviceArtifact.STATUS_PENDING);
        artifact.setUploadTokenHash("somehash");
        when(artifactRepository.findById(6L)).thenReturn(Optional.of(artifact));

        service.reportStatus("dev1", 6L, "FAILED", "Screen capture not supported");

        assertEquals(DeviceArtifact.STATUS_FAILED, artifact.getStatus());
        assertEquals("Screen capture not supported", artifact.getErrorMessage());
        org.junit.jupiter.api.Assertions.assertNull(artifact.getUploadTokenHash());
    }

    @Test
    @DisplayName("Уже полученный артефакт повторным отчётом о сбое не перезаписывается")
    void reportStatusDoesNotOverrideReady() {
        DeviceArtifact artifact = new DeviceArtifact();
        artifact.setId(8L);
        artifact.setDeviceId("dev1");
        artifact.setStatus(DeviceArtifact.STATUS_READY);
        when(artifactRepository.findById(8L)).thenReturn(Optional.of(artifact));

        service.reportStatus("dev1", 8L, "FAILED", "late failure");

        assertEquals(DeviceArtifact.STATUS_READY, artifact.getStatus());
        verify(artifactRepository, never()).save(any());
    }

    @Test
    @DisplayName("listByDevice: файла нет в хранилище → downloadable=false и без downloadUrl (панель не зовёт 404)")
    void listMarksMissingContentAsNotDownloadable() {
        DeviceArtifact missing = new DeviceArtifact();
        missing.setId(5L);
        missing.setDeviceId("dev1");
        missing.setKind(DeviceArtifact.KIND_SCREENSHOT);
        missing.setStatus(DeviceArtifact.STATUS_READY);
        missing.setStorageKey("gone-key");

        DeviceArtifact present = new DeviceArtifact();
        present.setId(6L);
        present.setDeviceId("dev1");
        present.setKind(DeviceArtifact.KIND_SCREENSHOT);
        present.setStatus(DeviceArtifact.STATUS_READY);
        present.setStorageKey("present-key");

        when(artifactRepository.findByDeviceIdOrderByCreatedAtDesc("dev1"))
                .thenReturn(List.of(missing, present));
        when(storage.exists("gone-key")).thenReturn(false);
        when(storage.exists("present-key")).thenReturn(true);

        List<DeviceArtifactDto> dtos = service.listByDevice("dev1");

        assertEquals(2, dtos.size());
        // Запись «READY», но файла нет → скачивание не предлагается (иначе 404 в браузере).
        assertEquals(Boolean.FALSE, dtos.get(0).getDownloadable());
        assertNull(dtos.get(0).getDownloadUrl());
        // Файл на месте → скачивание доступно, ссылка корректная.
        assertEquals(Boolean.TRUE, dtos.get(1).getDownloadable());
        assertEquals("/api/artifacts/6/content", dtos.get(1).getDownloadUrl());
    }
}
