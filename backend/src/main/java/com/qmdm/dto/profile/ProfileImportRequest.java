package com.qmdm.dto.profile;

import lombok.Data;

/**
 * Импорт профиля (PI1): тот же состав, что у экспорта, плюс правила конфликта и подтверждение
 * опасных полей.
 *
 * <p>Импорт идёт через те же проверки, что и обычное создание: неизвестное поле → {@code 400},
 * опасное поле без роли ADMIN и подтверждения → {@code 403} (ADR-022 §2.5).
 */
@Data
public class ProfileImportRequest extends ProfileExportDto {

    /** Перезаписать профиль с таким же именем (иначе — {@code 409}). */
    private Boolean overwrite;

    /** Явное подтверждение опасных полей (как в обычном создании/изменении профиля). */
    private Boolean confirmDangerous;
}
