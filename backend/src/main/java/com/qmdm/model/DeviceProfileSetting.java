package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Одно переопределение профиля: {@code field_key} → {@code value}.
 *
 * <p><b>Почему key/value, а не широкая таблица-копия {@code configurations}.</b> Ключ обязан
 * входить в белый список ({@code ProfileFieldRegistry}) — это проверяется на записи, поэтому
 * «неизвестное поле» в профиль попасть не может. Вторая 116-колоночная таблица-близнец
 * конфигурации дублировала бы модель и требовала бы миграции при каждом новом поле.
 *
 * <p>Пустое значение = «поле не задано» (переопределение снимается), поэтому {@code NULL} в
 * {@code value} допустим, но сервис его не пишет.
 *
 * <p>Связь с профилем — плоская строка ({@code profile_id}), а не {@code @ManyToOne}: так
 * коллекции не тянут ленивую загрузку и не появляются циклические {@code equals/hashCode}
 * ({@code 02-server-backend.md} §6a.2). Удаление профиля каскадно (FK {@code ON DELETE CASCADE}).
 */
@Entity
@Table(name = "device_profile_settings")
@Data
@NoArgsConstructor
public class DeviceProfileSetting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "profile_id", nullable = false, length = 255)
    private String profileId;

    /** Ключ поля из белого списка {@code ProfileFieldRegistry} (например {@code kioskScreenOn}). */
    @Column(name = "field_key", nullable = false, length = 64)
    private String fieldKey;

    @Column(name = "value", length = 4096)
    private String value;

    public DeviceProfileSetting(String profileId, String fieldKey, String value) {
        this.profileId = profileId;
        this.fieldKey = fieldKey;
        this.value = value;
    }
}
