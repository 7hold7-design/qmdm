package com.qmdm.dto.remote;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/**
 * Запрос сессии удалённого управления (G10): {@code POST /api/devices/{deviceId}/remote-sessions}.
 *
 * <p><b>Тело почти пустое — и это осознанно.</b> Параметры сессии (fps, ширина кадра, TTL)
 * приходят <b>из настроек сервера</b>, а не от панели: клиент не должен иметь возможности
 * потребовать 30 fps или бесконечный TTL, потому что это ломает и устройство (платформенный
 * rate-limit {@code takeScreenshot}), и модель безопасности (сессия без ограничения срока).
 *
 * <p>Поля-подсказки ниже необязательны и лишь <b>сужают</b> серверные значения: сервер
 * всё равно применяет свои границы. Так администратор может попросить «плавнее» на слабом
 * канале, но не может попросить «быстрее предела».
 */
@Data
public class RemoteSessionRequest {

    /** Желаемая частота кадров. Сервер ограничит её сверху (по умолчанию 3 fps). */
    @Min(value = 1, message = "Минимум 1 кадр/с")
    @Max(value = 15, message = "Максимум 15 кадров/с")
    private Integer fps;

    /** Желаемая максимальная ширина кадра (px). Legacy. Сервер ограничит её сверху. */
    @Min(value = 320, message = "Минимум 320 px")
    @Max(value = 1920, message = "Максимум 1920 px")
    private Integer maxWidth;

    /**
     * Желаемая максимальная <b>длинная сторона</b> кадра (px) — ограничивает площадь кадра
     * (техдолг №38). Сервер ограничит её сверху.
     */
    @Min(value = 320, message = "Минимум 320 px")
    @Max(value = 1920, message = "Максимум 1920 px")
    private Integer maxLongSide;
}
