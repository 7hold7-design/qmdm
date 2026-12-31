package com.qmdm.dto.lost;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * Состояние режима «Потеряно» (ответ панели). Значение контактов возвращается — это не секреты,
 * а данные для показа администратору. Секретов нет.
 */
@Data
public class LostModeDto {

    private String deviceId;
    private Boolean enabled;
    private String message;
    private String contactPhone;
    private String contactEmail;
    /** Когда режим включён ({@code null} — не активен). */
    private LocalDateTime activatedAt;
    /** Логин администратора, включившего режим. */
    private String activatedBy;
}
