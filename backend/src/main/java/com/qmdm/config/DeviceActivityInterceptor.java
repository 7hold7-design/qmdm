package com.qmdm.config;

import com.qmdm.service.DeviceService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;

/**
 * «Любое обращение устройства = активность».
 *
 * <p><b>Зачем.</b> «Последняя активность» в панели ({@code devices.last_seen}) раньше обновлялась
 * только при приёме device info и detailed info — а их клиент шлёт периодическими воркерами не
 * чаще <b>15 минут</b> (минимум WorkManager). Из-за этого статус «Онлайн» (порог 5 мин) «мигал»,
 * хотя устройство фактически активно. При этом локации устройство шлёт ~раз в минуту, но это
 * активностью не считалось.
 *
 * <p><b>Решение.</b> Перехватчик на контуре устройств ({@code /rest/**}) берёт переменную пути
 * {@code number} (device id) из сопоставленного обработчика и обновляет {@code last_seen}. Так
 * отметка становится честной и свежей с частотой реальных обращений (для локаций — ~1/мин) без
 * дополнительного трафика и без участия клиента.
 *
 * <p><b>Границы.</b> Отметка вспомогательная: любая её ошибка логируется и <b>не</b> влияет на
 * обработку запроса устройства. Запросы панели ({@code /api/**}) не затрагиваются (интерцептор
 * зарегистрирован только на {@code /rest/**}, и переменной {@code number} у них нет).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeviceActivityInterceptor implements HandlerInterceptor {

    private final DeviceService deviceService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        try {
            Object attribute = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
            if (attribute instanceof Map<?, ?> variables) {
                Object number = variables.get("number");
                if (number != null && !String.valueOf(number).isBlank()) {
                    deviceService.touchLastSeen(String.valueOf(number));
                }
            }
        } catch (Exception ex) {
            // Вспомогательная отметка не должна ломать обработку запроса устройства.
            log.warn("Device activity touch failed: {}", ex.getMessage());
        }
        return true;
    }
}
