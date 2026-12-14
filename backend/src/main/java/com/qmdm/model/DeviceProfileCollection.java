package com.qmdm.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.Map;

/**
 * Элемент <b>коллекции</b> профиля (Phase 3): приложение, файл, APN, действие или настройка
 * приложения, которым профиль управляет по стратегии добавления/исключения/замены.
 *
 * <p><b>Почему payload — JSON, а не широкая таблица.</b> Элемент уже существует как контракт
 * клиента ({@code ServerConfig.Application}, {@code RemoteFile}, {@code ApnSettings},
 * {@code Action}, {@code ApplicationSetting}); хранить его копию столбцами означало бы вторую
 * конфигурацию с миграцией на каждое новое поле APK.
 *
 * <p><b>Правила JSONB (инцидент №43).</b> Тип — {@code Map<String,Object>}: сериализация и
 * десериализация симметричны, производных getter-свойств нет, «чужие» поля не ломают round-trip
 * ({@code @JsonIgnoreProperties(ignoreUnknown = true)}). Проверяется тестом строгим
 * {@code ObjectMapper} (§6a.2.7 {@code 02-server-backend.md}).
 */
@Entity
@Table(name = "device_profile_collections")
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class DeviceProfileCollection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "profile_id", nullable = false, length = 255)
    private String profileId;

    /** {@code APPLICATIONS} | {@code FILES} | {@code APN} | {@code ACTIONS} | {@code APPLICATION_SETTINGS}. */
    @Column(name = "kind", nullable = false, length = 32)
    private String kind;

    /** {@code ADD} | {@code EXCLUDE} | {@code REPLACE}. */
    @Column(name = "strategy", nullable = false, length = 16)
    private String strategy;

    /** Ключ идентичности: {@code pkg}, {@code path}, {@code entryName}, {@code action|packageId}, {@code packageId|name}. */
    @Column(name = "item_key", nullable = false, length = 255)
    private String itemKey;

    /** Элемент как JSON DTO конфигурации; для {@code EXCLUDE} — {@code null} (нужен только ключ). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload")
    private Map<String, Object> payload;

    /** Позиция внутри вида: порядок элементов результата (и подсказка в UI). */
    @Column(name = "position", nullable = false)
    private Integer position = 0;

    public DeviceProfileCollection(String profileId, String kind, String strategy, String itemKey,
                                   Map<String, Object> payload, Integer position) {
        this.profileId = profileId;
        this.kind = kind;
        this.strategy = strategy;
        this.itemKey = itemKey;
        this.payload = payload;
        this.position = position == null ? 0 : position;
    }
}
