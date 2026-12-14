package com.qmdm.dto.profile;

import jakarta.validation.Valid;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * Замена коллекций профиля (PC2): элементы + явное подтверждение опасных видов.
 *
 * <p>Подтверждение нужно потому, что коллекция {@code APN} несёт пароль точки доступа — как и
 * поле {@code apnOverrideEnabled}, это действие уровня администратора (ADR-022 §2.5).
 */
@Data
public class ProfileCollectionsRequest {

    @Valid
    private List<ProfileCollectionItemDto> items = new ArrayList<>();

    /** Явное подтверждение опасных видов коллекций (APN). */
    private Boolean confirmDangerous;
}
