package com.qmdm.dto.profile;

import lombok.Data;

import java.util.Map;

/**
 * Кандидат для редактора коллекций профиля: элемент, который уже есть в конфигурации, — в том
 * виде, в каком он уходит устройству (payload).
 *
 * <p>Такой подход убирает дублирование форм: APK, файлы и точки доступа заводятся штатными
 * разделами панели, а профиль лишь выбирает их (приём уже используется в «импорте приложений из
 * инвентаря», §4.8c {@code 03-api-contracts.md}).
 */
@Data
public class ProfileCollectionCatalogItemDto {

    /** {@code APPLICATIONS} | {@code FILES} | {@code APN} | {@code ACTIONS} | {@code APPLICATION_SETTINGS}. */
    private String kind;

    /** Ключ идентичности (по нему элемент профиля переопределяет элемент конфигурации). */
    private String itemKey;

    /** Человекочитаемое название для списка выбора. */
    private String label;

    /** Элемент как JSON DTO конфигурации — то, что попадёт в профиль. */
    private Map<String, Object> payload;
}
