package com.qmdm.controller.hmdm;

import com.qmdm.dto.app.AppInventoryRequest;
import com.qmdm.service.DeviceAppService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Контур устройств для инвентаря приложений (V41): приём снимка списка приложений
 * (ответ на команду {@code SCAN_APPS}).
 *
 * <p><b>Почему отдельный контроллер.</b> {@code HmdmPublicApiController} уже большой, а
 * маршрут относится к новой функциональности (инвентарь приложений). Разделение
 * сохраняет навигацию: устройство-ориентированные «плагины» — отдельные контроллеры
 * (логи/локации — {@code HmdmPublicApiController}, файлы — {@code DeviceFileApiController}).
 *
 * <p><b>Доступ.</b> {@code /rest/**} публичен, защита — HMAC-подпись
 * ({@code HmacSignatureFilter}). Сервис дополнительно проверяет, что устройство
 * зарегистрировано ({@code 403}), и валидирует данные ({@code 04-security-mdm.md} §2).
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class DeviceAppApiController {

    private final DeviceAppService deviceAppService;

    /**
     * Снимок списка приложений с устройства (ответ на {@code SCAN_APPS}).
     *
     * @return число сохранённых записей (устройство подтверждает, что данные приняты)
     */
    @PutMapping("/rest/plugins/deviceapps/list/{number}")
    public ResponseEntity<Map<String, Integer>> saveInventory(
            @PathVariable String number,
            @RequestBody AppInventoryRequest request) {
        int saved = deviceAppService.saveFromDevice(number, request);
        return ResponseEntity.ok(Map.of("recorded", saved));
    }
}
