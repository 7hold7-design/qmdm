package com.qmdm.dto.app;

import lombok.Data;

/**
 * Одна запись инвентаря приложений устройства.
 *
 * <p>Используется в обоих направлениях, чтобы TS-тип на фронтенде оставался один и совпадал
 * с Java-контрактом ({@code .clinerules/03-api-contracts.md} §5):
 * <ul>
 *   <li>устройство → сервер: элемент {@link AppInventoryRequest#getEntries()};</li>
 *   <li>панель → сервер: элемент {@link ImportAppsRequest#getPackages()} (администратор
 *       выбирает, что импортировать).</li>
 * </ul>
 *
 * <p>Значения приходят из публичного контура, поэтому сервер их валидирует (пакет — по
 * шаблону, строки — по длине, управляющие символы удаляются).
 */
@Data
public class AppEntryDto {

    /** Идентификатор пакета. */
    private String pkg;

    /** Отображаемое имя (label). */
    private String name;

    /** Версия (versionName). */
    private String version;

    /** Системное ли приложение. */
    private Boolean system;

    /** Включено ли приложение. */
    private Boolean enabled;
}
