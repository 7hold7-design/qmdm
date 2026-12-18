package com.qmdm.dto;

import lombok.Data;

/**
 * Производный пароль администратора клиента (D20) — ответ панели.
 *
 * <p>Значение <b>не является секретом</b> (выводится из серийного номера, который панель показывает
 * в снимке {@code info}), но это доступ к админ-панели устройства: эндпоинт ограничен правом
 * {@code device:write} и аудируется; в аудит и логи значение не пишется
 * ({@code .clinerules/04-security-mdm.md} §1.2, §6, §7).
 *
 * <p>Панель обязана показать администратору <b>оговорки</b> ({@link #warning}) и какой пароль
 * действует фактически ({@link #effectiveSource}): производный работает только когда в конфигурации
 * не задан онлайн-пароль и администратор не задал локальный override (сервер его не видит).
 */
@Data
public class DeviceAdminPasswordDto {

    /** Номер устройства ({@code devices.device_id}). */
    private String deviceId;

    /** От чего посчитано: {@code SERIAL} | {@code IMEI} | {@code DEVICE_ID} | {@code NONE}. */
    private String identitySource;

    /** Значение identity, использованное для расчёта ({@code null}, если источника нет). */
    private String identity;

    /** Производный пароль — 6 цифр ({@code null}, если identity нет). */
    private String derivedPassword;

    /** Задан ли онлайн-пароль в конфигурации устройства (тогда производный не действует). */
    private Boolean onlinePasswordSet;

    /** Какой пароль действует фактически: {@code ONLINE} | {@code DERIVED} | {@code NONE}. */
    private String effectiveSource;

    /** Оговорки для UI (локальный override серверу не виден; identity не от serial). */
    private String warning;
}
