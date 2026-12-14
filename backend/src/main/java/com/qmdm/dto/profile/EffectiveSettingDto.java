package com.qmdm.dto.profile;

import lombok.Data;

/**
 * Эффективное значение одного поля на устройстве — с указанием <b>источника</b>.
 *
 * <p>Это ответ на вопрос «почему на устройстве именно так»: администратор видит и базовое
 * значение конфигурации, и то, какой профиль его перекрыл.
 */
@Data
public class EffectiveSettingDto {

    private String key;
    private String label;
    private String section;

    /** {@code BOOL} | {@code INT} | {@code STRING} | {@code ENUM}. */
    private String type;

    /** Значение, которое получит устройство. */
    private String value;

    /** {@code CONFIG} — из конфигурации; {@code PROFILE} — перекрыто профилем. */
    private String source;

    /** Заполняется при {@code source = PROFILE}. */
    private String profileId;
    private String profileName;
    private String scope;

    /** Значение из конфигурации (до наложения профилей) — показывается как «было». */
    private String baseValue;

    /** Поле переопределено профилем (сравнение по значению: удобно для фильтра в UI). */
    private Boolean overridden;

    /**
     * Опасное поле (Phase 2): допустимо только в профиле, назначенном на отдельное устройство,
     * требует роли ADMIN и подтверждения.
     */
    private boolean dangerous;

    /** Значение задано профилем, но <b>не применено</b>: опасное поле из профиля уровня группы. */
    private Boolean blocked;
}
