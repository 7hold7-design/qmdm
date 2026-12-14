package com.qmdm.dto.profile;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Map;

/**
 * Элемент <b>коллекции</b> профиля (Phase 3): приложение, файл, APN, действие или настройка
 * приложения, которым профиль управляет по стратегии добавления/исключения/замены.
 *
 * <p>Payload — JSON <b>существующего контракта клиента</b> ({@code ServerConfig.Application},
 * {@code RemoteFile}, {@code ApnSettings}, {@code Action}, {@code ApplicationSetting}), поэтому
 * профиль не заводит «вторую конфигурацию»: элемент читается теми же DTO, что и в конфигурации.
 */
@Data
public class ProfileCollectionItemDto {

    /** {@code APPLICATIONS} | {@code FILES} | {@code APN} | {@code ACTIONS} | {@code APPLICATION_SETTINGS}. */
    @NotBlank(message = "Вид коллекции обязателен")
    @Pattern(regexp = "^[A-Z_]{3,32}$", message = "Неизвестный вид коллекции")
    private String kind;

    /** {@code ADD} | {@code EXCLUDE} | {@code REPLACE}. */
    @NotBlank(message = "Стратегия коллекции обязательна")
    @Pattern(regexp = "^(ADD|EXCLUDE|REPLACE)$", message = "Стратегия: ADD, EXCLUDE или REPLACE")
    private String strategy;

    /**
     * Ключ идентичности (заполняется <b>сервером</b>: {@code pkg}, {@code path}, {@code entryName},
     * {@code action|packageId}, {@code packageId|name}) — по нему элемент ищется в базовом списке.
     */
    @Size(max = 255, message = "Ключ элемента не длиннее 255 символов")
    private String itemKey;

    /** Элемент как JSON DTO конфигурации; для {@code EXCLUDE} не требуется. */
    private Map<String, Object> payload;

    /** Позиция внутри вида (порядок элементов результата). */
    private Integer position;
}
