package com.qmdm.controller.hmdm;

import com.qmdm.dto.artifact.ArtifactStatusRequest;
import com.qmdm.dto.artifact.FileListingRequest;
import com.qmdm.service.ArtifactService;
import com.qmdm.service.DeviceFileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Контур устройств для удалённой поддержки (B3): снимки каталогов и отчёты об артефактах.
 *
 * <p><b>Почему отдельный контроллер.</b> {@code HmdmPublicApiController} уже большой, а эти
 * маршруты относятся к новой функциональности (B3), а не к HMDM-совместимости. Разделение
 * сохраняет навигацию: «плагины устройств» (логи, локации, файлы) в одном месте.
 *
 * <p><b>Доступ.</b> {@code /rest/**} публичен, защита — HMAC-подпись
 * ({@code HmacSignatureFilter}). Дополнительно каждый сервис сам проверяет, что устройство
 * зарегистрировано ({@code 403}), а отчёт об артефакте — что артефакт принадлежит именно
 * этому устройству ({@code 04-security-mdm.md} §2.2).
 *
 * <p>Заявка и приём содержимого артефакта живут в {@code HmdmPublicApiController}:
 * приём содержимого идёт <b>без</b> HMAC-проверки (одноразовый токен вместо подписи), и
 * держать его рядом с остальными «бесподписными» исключениями удобнее.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class DeviceFileApiController {

    private final DeviceFileService deviceFileService;
    private final ArtifactService artifactService;

    /**
     * Снимок каталога с устройства (ответ на {@code LIST_FILES}).
     *
     * @return число сохранённых записей (устройство подтверждает, что данные приняты)
     */
    @PutMapping("/rest/plugins/devicefiles/list/{number}")
    public ResponseEntity<Map<String, Integer>> saveListing(
            @PathVariable String number,
            @RequestBody FileListingRequest request) {
        int saved = deviceFileService.saveFromDevice(number, request);
        return ResponseEntity.ok(Map.of("recorded", saved));
    }

    /**
     * Отчёт устройства о судьбе артефакта ({@code READY}/{@code FAILED}).
     *
     * <p>Нужен, чтобы команда не «зависла» в статусе {@code SENT}: устройство не может
     * вызвать панельный {@code ack} (там JWT), поэтому отчитывается здесь.
     */
    @PostMapping("/rest/plugins/devicefiles/artifact/{number}/status")
    public ResponseEntity<Void> reportArtifactStatus(
            @PathVariable String number,
            @RequestBody ArtifactStatusRequest request) {
        artifactService.reportStatus(number,
                request != null ? request.getArtifactId() : null,
                request != null ? request.getStatus() : null,
                request != null ? request.getErrorMessage() : null);
        return ResponseEntity.ok().build();
    }
}
