package com.qmdm.dto.lost;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Запрос на включение режима «Потеряно» (панель). Текст и контакты — недоверенный ввод:
 * нормализуются {@code LostModePolicy} (управляющие символы, длины). Обязательно хотя бы одно
 * контактное поле — иначе экран потери был бы бесполезен (проверяет сервис).
 */
@Data
public class LostModeRequest {

    /** Сообщение на экране потери (до 500 знаков). */
    @Size(max = 500, message = "Сообщение не должно превышать 500 символов")
    private String message;

    /** Телефон для возврата. */
    @Size(max = 64, message = "Телефон не должен превышать 64 символа")
    private String contactPhone;

    /** E-mail для возврата. */
    @Size(max = 255, message = "E-mail не должен превышать 255 символов")
    private String contactEmail;

    /**
     * Срок действия режима в часах (1..720). {@code null}/0 — 7 суток по умолчанию.
     * Хранится для будущего авто-снятия; в MVP снятие выполняется вручную.
     */
    @Min(value = 1, message = "Срок должен быть не меньше 1 часа")
    @Max(value = 720, message = "Срок должен быть не больше 720 часов")
    private Integer ttlHours;
}
