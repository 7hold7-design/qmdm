package com.qmdm.dto.profile;

import lombok.Data;

/**
 * Назначение профиля (строка списка «профили устройства/группы»).
 *
 * <p>Порядок строк = порядок применения: первая строка сильнее всех последующих.
 */
@Data
public class ProfileAssignmentDto {

    private String profileId;
    private String profileName;

    /** {@code GROUP} — профиль узла дерева; {@code DEVICE} — профиль конкретного устройства. */
    private String scope;

    /** {@code Group#getId()} для {@code GROUP}, {@code Device#getDeviceId()} для {@code DEVICE}. */
    private String targetId;

    /** Человекочитаемое имя цели (название узла или устройства) — для журнала и UI. */
    private String targetName;

    /** Порядок внутри уровня: меньше = сильнее. */
    private Integer priority;

    /** Профиль включён ({@code false} — назначение сохранено, но не применяется). */
    private Boolean enabled;

    /** Сколько полей профиль переопределяет (подсказка в UI). */
    private Integer settingsCount;

    /**
     * Профиль содержит опасные поля (смена сервера, VPN, ограничения устройства, TOTP, стирание
     * данных): назначается только на отдельное устройство; запись требует ADMIN и подтверждения.
     */
    private Boolean dangerous;
}

