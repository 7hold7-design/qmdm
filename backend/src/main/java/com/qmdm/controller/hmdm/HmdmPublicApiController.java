package com.qmdm.controller.hmdm;

import com.qmdm.dto.hmdm.*;
import com.qmdm.service.DeviceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/rest")
public class HmdmPublicApiController {

    private final DeviceService deviceService;
    private final com.qmdm.service.DeviceLogService deviceLogService;
    private final com.qmdm.service.LocationService locationService;
    private final com.qmdm.service.AuditService auditService;
    private final com.qmdm.service.ArtifactService artifactService;
    private final com.qmdm.service.remote.RemoteSessionService remoteSessionService;
    private final com.qmdm.service.DeviceSecurityService deviceSecurityService;
    /** Подтверждения сообщений администратора (Этап 1): DELIVERED/READ от устройства. */
    private final com.qmdm.service.message.MessageService messageService;

    // ==================== Удалённое управление (G10) ====================
    //
    // Порядок вызовов: сервер «будит» устройство push-командой START_REMOTE_CONTROL →
    // устройство поднимает foreground-сервис (с ВИДИМЫМ уведомлением) → подтверждает
    // готовность и получает одноразовый токен (claim) → работает → отчитывается о закрытии.
    //
    // Токен выдаётся не в push, а здесь: push идёт через брокер, а токен — секрет момента,
    // который должен быть получен по HMAC-подписанному каналу (04-security-mdm.md §7).

    /**
     * Подтверждение готовности устройства к сессии: выдаёт одноразовый токен (R17).
     *
     * <p>Смысл вызова — «foreground-сервис поднят, уведомление-индикатор показано, готов
     * подключаться». Сервер проверяет политику повторно (за время между запросом панели и
     * этим вызовом конфигурация могла измениться) и только затем выдаёт токен.
     *
     * <p>Номер устройства берётся из <b>пути</b>, а не из тела: подписью подтверждается
     * именно он, поэтому подделать «чужой номер» нельзя.
     */
    @PostMapping("/remote/claim/{number}")
    public ResponseEntity<com.qmdm.dto.remote.RemoteClaimResponse> claimRemoteSession(
            @PathVariable String number,
            @RequestBody(required = false) com.qmdm.dto.remote.RemoteClaimRequest request) {
        return ResponseEntity.ok(remoteSessionService.claim(number, request));
    }

    /**
     * Параметры текущей сессии (R18): устройство может перечитать их при переподключении.
     *
     * <p>Отдаёт те же значения, что и {@code claim}, но <b>без токена</b>: повторная выдача
     * токена «по запросу» позволила бы возобновить уже завершённый доступ к экрану.
     *
     * @return параметры сессии либо {@code 404}, если живой сессии нет
     */
    @GetMapping("/remote/config/{number}")
    public ResponseEntity<Map<String, Object>> getRemoteSessionConfig(@PathVariable String number) {
        return remoteSessionService.findLiveByDevice(number)
                .map(session -> {
                    // LinkedHashMap, а не Map.of: Map.of падает на null-значении,
                    // а часть полей (fps/maxWidth) может быть не заполнена.
                    Map<String, Object> body = new java.util.LinkedHashMap<>();
                    body.put("sessionId", session.getId());
                    body.put("status", session.getStatus());
                    body.put("fps", session.getFps() == null ? 0 : session.getFps());
                    body.put("maxWidth", session.getMaxWidth() == null ? 0 : session.getMaxWidth());
                    // Длинная сторона (техдолг №38): новые клиенты читают это поле.
                    body.put("maxLongSide", session.getMaxLongSide() == null
                            ? (session.getMaxWidth() == null ? 0 : session.getMaxWidth())
                            : session.getMaxLongSide());
                    body.put("injectionAllowed", session.isInjectionAllowed());
                    return ResponseEntity.ok(body);
                })
                .orElseThrow(() -> new ResponseStatusException(
                        org.springframework.http.HttpStatus.NOT_FOUND,
                        "Активной сессии не найдено"));
    }

    /**
     * Отчёт устройства о завершении сессии (R19).
     *
     * <p>Причина обязательна — иначе индикатор в панели «висел» бы на несуществующей сессии,
     * а по журналу нельзя было бы отличить остановку администратором от пропажи связи.
     */
    @PostMapping("/remote/close/{number}")
    public ResponseEntity<Void> closeRemoteSession(
            @PathVariable String number,
            @RequestBody(required = false) com.qmdm.dto.remote.RemoteCloseRequest request) {
        remoteSessionService.close(number, request);
        return ResponseEntity.ok().build();
    }

    // ==================== Удалённая поддержка (B3) ====================

    /**
     * Заявка устройства на выгрузку артефакта: выдаёт одноразовый токен.
     *
     * <p>Запрос подписан HMAC (как и остальной контур), поэтому токен получает только
     * устройство, подтвердившее свою идентичность. Дальше содержимое заливается по токену —
     * бинарные данные через HMAC-фильтр (тело читается как UTF-8) не прошли бы.
     *
     * <p>Номер устройства берётся из пути, как у остальных маршрутов контура
     * ({@code R1}–{@code R16}): значение из тела недоверенное и использоваться не должно.
     */
    @PostMapping("/artifacts/declare/{number}")
    public ResponseEntity<com.qmdm.dto.artifact.ArtifactDeclareResponse> declareArtifact(
            @PathVariable String number,
            @RequestBody com.qmdm.dto.artifact.ArtifactDeclareRequest request) {
        return ResponseEntity.ok(artifactService.declare(number, request));
    }

    /**
     * Приём содержимого артефакта по одноразовому токену.
     *
     * <p>Путь исключён из HMAC-проверки ({@code qmdm.security.signature-exempt-paths}):
     * подпись строится по телу как UTF-8-строке, а снимок экрана — бинарный. Роль подписи
     * здесь выполняет токен: он одноразовый, привязан к устройству и ограничен по времени.
     */
    @PostMapping("/artifacts/upload/{token}")
    public ResponseEntity<Void> uploadArtifactContent(
            @PathVariable String token,
            jakarta.servlet.http.HttpServletRequest httpRequest) {
        try {
            artifactService.storeUpload(token, httpRequest.getInputStream());
        } catch (java.io.IOException e) {
            log.warn("Failed to read artifact upload body: {}", e.getMessage());
            throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "Cannot read upload body");
        }
        return ResponseEntity.ok().build();
    }

    // ==================== Основные методы синхронизации ====================

    @PostMapping("/public/sync/configuration/{number}")
    public ResponseEntity<ServerConfigResponse> enrollAndGetConfig(
            @PathVariable String number,
            @RequestHeader(value = "X-Request-Signature", required = false) String signature,
            @RequestHeader(value = "X-CPU-Arch",        required = false) String cpuArch,
            @RequestBody(required = false) DeviceEnrollOptions enrollOptions) {

        log.info("Enroll request: deviceNumber={}, options={}", number, enrollOptions);
        
        // Сервис проверит наличие IMEI/deviceNumber в базе и выбросит 403, если устройства нет
        ServerConfigResponse response = deviceService.getHmdmConfigForDevice(number, enrollOptions, cpuArch);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/public/sync/configuration/{number}")
    public ResponseEntity<ServerConfigResponse> getConfig(
            @PathVariable String number,
            @RequestHeader(value = "X-Request-Signature", required = false) String signature,
            @RequestHeader(value = "X-CPU-Arch",        required = false) String cpuArch) {

        log.info("Get config request: deviceNumber={}", number);
        ServerConfigResponse response = deviceService.getHmdmConfigForDevice(number, null, cpuArch);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/public/sync/info")
    public ResponseEntity<Void> sendDeviceInfo(@RequestBody DeviceInfo deviceInfo) {
        log.info("Device info received: deviceId={}", deviceInfo.getDeviceId());
        deviceService.processDeviceInfo(deviceInfo);
        return ResponseEntity.ok().build();
    }

    // ==================== Обработка ошибок регистрации ====================
    
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleEnrollmentError(ResponseStatusException ex) {
        log.warn("Enrollment error: {}", ex.getReason());
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of(
                "status", "ERROR",
                "message", ex.getReason() != null ? ex.getReason() : "Enrollment rejected"
        ));
    }

    // ==================== Push-уведомления ====================

    @GetMapping("/notifications/device/{number}")
    public ResponseEntity<PushResponse> queryPushNotifications(
            @PathVariable String number,
            @RequestHeader(value = "X-Request-Signature", required = false) String signature) {
        log.info("Push notifications (short polling) for device: {}", number);
        PushResponse response = new PushResponse();
        response.setStatus("OK");
        List<com.qmdm.dto.hmdm.PushMessage> pushes = deviceService.getPendingPushMessages(number);
        if (!pushes.isEmpty()) response.setData(pushes);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/notification/polling/{number}")
    public ResponseEntity<PushResponse> queryPushLongPolling(
            @PathVariable String number,
            @RequestHeader(value = "X-Request-Signature", required = false) String signature) {
        log.info("Push notifications (long polling) for device: {}", number);
        PushResponse response = new PushResponse();
        response.setStatus("OK");
        List<com.qmdm.dto.hmdm.PushMessage> pushes = deviceService.getPendingPushMessages(number);
        if (!pushes.isEmpty()) response.setData(pushes);
        return ResponseEntity.ok(response);
    }

    // ==================== Плагин логов ====================

    @GetMapping("/plugins/devicelog/log/rules/{number}")
    public ResponseEntity<RemoteLogConfigResponse> getRemoteLogConfig(@PathVariable String number) {
        log.info("Get remote log config for device: {}", number);
        return ResponseEntity.ok(deviceService.buildRemoteLogConfigForDevice(number));
    }

    @PostMapping("/plugins/devicelog/log/list/{number}")
    public ResponseEntity<Void> sendLogs(
            @PathVariable String number,
            @RequestBody List<RemoteLogItem> logItems) {
        int saved = deviceLogService.saveFromDevice(number, logItems);
        log.info("Received {} log items from device {} (saved {})", logItems.size(), number, saved);
        return ResponseEntity.ok().build();
    }

    // ==================== Плагин детальной информации ====================

    @PutMapping("/plugins/deviceinfo/deviceinfo/public/{number}")
    public ResponseEntity<Void> sendDetailedInfo(
            @PathVariable String number,
            @RequestBody List<DetailedInfo> infoItems) {
        log.info("Received detailed info items from device: {}", number);
        deviceService.saveDetailedInfo(number, infoItems);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/plugins/deviceinfo/deviceinfo-plugin-settings/device/{number}")
    public ResponseEntity<DetailedInfoConfigResponse> getDetailedInfoConfig(@PathVariable String number) {
        log.info("Get detailed info config for device: {}", number);
        DetailedInfoConfigResponse response = new DetailedInfoConfigResponse();
        response.setStatus("OK");
        response.setData(deviceService.getDetailedInfoConfigForDevice(number));
        return ResponseEntity.ok(response);
    }

    // ==================== Состояние безопасности (G9) ====================

    /**
     * Отчёт устройства о состоянии безопасности (G9): статус шифрования, активность VPN,
     * число установленных CA.
     *
     * <p>Почему отдельный эндпоинт, а не поле в detailed info: эти данные нужны compliance
     * (оценка требования шифрования/VPN/сертификатов) и не зависят от расписания detailed info —
     * устройство отправляет их после применения политик. Данные недоверенные, но <b>секретов
     * не содержат</b> (только состояние и счётчики), поэтому проходят обычный HMAC-контур.
     */
    @PostMapping("/devicesecurity/public/{number}")
    public ResponseEntity<Void> reportDeviceSecurity(
            @PathVariable String number,
            @RequestBody com.qmdm.dto.hmdm.DeviceSecurityReport report) {
        deviceSecurityService.saveReport(number, report);
        return ResponseEntity.ok().build();
    }

    // ==================== Плагин геолокации ====================

    @PutMapping("/plugins/devicelocations/public/update/{number}")
    public ResponseEntity<Void> sendLocations(
            @PathVariable String number,
            @RequestBody List<LocationItem> locationItems) {
        int saved = locationService.saveFromDevice(number, locationItems);
        log.info("Received {} location items from device {} (saved {})",
                 locationItems != null ? locationItems.size() : 0, number, saved);
        return ResponseEntity.ok().build();
    }

    // ==================== Плагин сброса устройства ====================

    @PostMapping("/plugins/devicereset/public/{number}")
    public ResponseEntity<Void> confirmDeviceReset(
            @PathVariable String number,
            @RequestBody DeviceInfo deviceInfo) {
        log.info("Device reset confirmed for device: {}", number);
        auditService.record(com.qmdm.service.AuditService.ACTION_DEVICE_CONFIRM,
                com.qmdm.service.AuditService.ENTITY_DEVICE, number,
                Map.of("confirmation", "factory_reset"));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/plugins/devicereset/public/reboot/{number}")
    public ResponseEntity<Void> confirmReboot(
            @PathVariable String number,
            @RequestBody DeviceInfo deviceInfo) {
        log.info("Reboot confirmed for device: {}", number);
        auditService.record(com.qmdm.service.AuditService.ACTION_DEVICE_CONFIRM,
                com.qmdm.service.AuditService.ENTITY_DEVICE, number,
                Map.of("confirmation", "reboot"));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/plugins/devicereset/public/password/{number}")
    public ResponseEntity<Void> confirmPasswordReset(
            @PathVariable String number,
            @RequestBody DeviceInfo deviceInfo) {
        log.info("Password reset confirmed for device: {}", number);
        auditService.record(com.qmdm.service.AuditService.ACTION_DEVICE_CONFIRM,
                com.qmdm.service.AuditService.ENTITY_DEVICE, number,
                Map.of("confirmation", "password_reset"));
        return ResponseEntity.ok().build();
    }

    // ==================== Сообщения администратора (Этап 1) ====================

    /**
     * Подтверждение сообщения устройством: {@code DELIVERED} (показано) или {@code READ} («Ознакомлен»).
     *
     * <p><b>Зачем отдельный вызов.</b> Сообщение остаётся {@code PENDING} до подтверждения:
     * публикация в брокер означает лишь «брокер принял», а офлайн-устройство забирает команду
     * опросом (≤15 минут). Только подтверждение устройства делает статус правдивым — иначе
     * в панели было бы «отправлено» для сообщения, которого никто не видел.
     *
     * <p>Номер устройства берётся из <b>пути</b> и сверяется с владельцем команды: подтвердить
     * чужое сообщение нельзя ({@code 04-security-mdm.md} §2.2). Ответ на «чужой id» и «чужой номер»
     * одинаков — перебором нельзя узнать, существует ли команда.
     */
    @PostMapping("/plugins/devicemessages/public/{number}/ack")
    public ResponseEntity<Void> messageAck(
            @PathVariable String number,
            @jakarta.validation.Valid @RequestBody MessageAckRequest request) {
        if (!messageService.acknowledge(number, request)) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,
                    "Сообщение не найдено для устройства");
        }
        return ResponseEntity.ok().build();
    }
}
