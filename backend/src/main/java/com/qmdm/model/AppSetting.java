package com.qmdm.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * Несекретная настройка панели, изменяемая из UI.
 *
 * <p>Хранит параметры отображения (например, шаблон URL тайлов карты), смена которых
 * ранее требовала пересборки frontend-образа. <b>Секреты здесь не хранятся</b>:
 * для них есть переменные окружения и защищённые хранилища
 * ({@code .clinerules/04-security-mdm.md} §4).
 */
@Entity
@Table(name = "app_settings")
@Data
@NoArgsConstructor
public class AppSetting {

    @Id
    @Column(name = "key", length = 128, nullable = false)
    private String key;

    @Column(name = "value", columnDefinition = "text")
    private String value;

    @Column(name = "description", length = 255)
    private String description;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now();
}
