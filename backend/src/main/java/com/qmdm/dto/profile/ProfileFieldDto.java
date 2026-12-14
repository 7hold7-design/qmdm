package com.qmdm.dto.profile;

import lombok.Data;

import java.util.List;

/**
 * Описание поля, которое <b>разрешено</b> переопределять в профиле (схема для формы панели).
 *
 * <p>Панель строит редактор профиля из этого списка: неразрешённое поле физически нельзя ввести,
 * а белый список на сервере и в UI — один и тот же ({@code ProfileFieldRegistry}).
 */
@Data
public class ProfileFieldDto {

    /** Ключ поля (он же — ключ в {@code settings} профиля и имя поля в {@code ServerConfig}). */
    private String key;

    private String label;

    /** Раздел формы («Режим киоска», «Геолокация и трек», …). */
    private String section;

    /** {@code BOOL} | {@code INT} | {@code STRING} | {@code ENUM}. */
    private String type;

    /** Опасное поле (Phase 2): требует роли ADMIN и подтверждения, на корневую группу не вешается. */
    private boolean dangerous;

    /** Для {@code INT}: границы значения. */
    private Integer min;
    private Integer max;

    /** Для {@code STRING}: предельная длина. */
    private Integer maxLength;

    /** Для {@code ENUM}: допустимые значения. */
    private List<String> allowed;

    /** Подсказка администратору (формат значения, смысл). */
    private String hint;

    /** Поле — адрес: принимается только {@code http(s)://}. */
    private boolean url;
}
