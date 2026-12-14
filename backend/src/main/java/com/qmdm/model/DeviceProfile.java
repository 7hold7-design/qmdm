package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Профиль устройства (SOTI-подобная модель): именованный набор настроек-<b>переопределений</b>,
 * который назначается на группу или на конкретное устройство и применяется <b>поверх</b>
 * базовой конфигурации, имея <b>приоритет над ней</b>.
 *
 * <p>Отдельная сущность (а не «ещё одна конфигурация») нужна потому, что профиль описывает
 * только исключения: он не содержит приложений, файлов, APN и сервера — то есть не может
 * «увести» устройство на другой контур или потерять список приложений.
 *
 * <p>Значения живут в {@link DeviceProfileSetting} (key/value, ключ — из белого списка
 * {@code ProfileFieldRegistry}), назначения — в {@link DeviceProfileAssignment}.
 *
 * <p>Имя уникально <b>без учёта регистра</b> (функциональный индекс
 * {@code ux_device_profiles_name}); {@code unique = true} здесь не ставим — DDL генерирует
 * Flyway, аннотация только вводила бы в заблуждение (как у {@link Group#name}).
 */
@Entity
@Table(name = "device_profiles")
@Data
@NoArgsConstructor
public class DeviceProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "description", length = 1000)
    private String description;

    /** {@code false} — профиль не применяется (назначения сохраняются: выключение обратимо). */
    @Column(name = "enabled", nullable = false)
    private Boolean enabled = true;

    /** Логин автора (для журнала); пароль/иные секреты здесь не хранятся. */
    @Column(name = "created_by", length = 255)
    private String createdBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
