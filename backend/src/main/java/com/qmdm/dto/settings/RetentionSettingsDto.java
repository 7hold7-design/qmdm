package com.qmdm.dto.settings;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/**
 * Единые политики хранения телеметрии (ретеншен), изменяемые из панели.
 *
 * <p>Все значения — <b>дни</b>. {@code 0} означает «не удалять автоматически»
 * (безопасный дефолт: лучше не удалить, чем удалить данные, которые владелец не
 * разрешал чистить). Верхняя граница (3650 ≈ 10 лет) ограничивает ввод от опечатки.
 *
 * <p><b>Переопределение на конфигурации.</b> Для логов устройства
 * ({@link #deviceLogDays}) и подробной информации ({@link #detailedInfoDays}) значения
 * ниже — <b>значение по умолчанию</b>; per-config поля {@code log_retention_days} и
 * {@code detailed_info_retention_days} имеют приоритет (нужны для разброса по парку).
 *
 * <p>Секретов DTO не содержит — это числовые параметры политики.
 */
@Data
public class RetentionSettingsDto {

    /** Удалённые логи устройства ({@code device_log}) — глобальное значение по умолчанию. */
    @Min(0) @Max(3650)
    private Integer deviceLogDays;

    /** Снимки подробной информации ({@code device_detailed_info}) — по умолчанию. */
    @Min(0) @Max(3650)
    private Integer detailedInfoDays;

    /** Точки геолокации ({@code device_locations}) — собственный срок хранения. */
    @Min(0) @Max(3650)
    private Integer locationDays;

    /** Журнал аудита действий администратора ({@code audit_log}). */
    @Min(0) @Max(3650)
    private Integer auditLogDays;

    /** История push-сообщений ({@code push_history}). */
    @Min(0) @Max(3650)
    private Integer pushHistoryDays;

    /** Оповещения геозон ({@code alerts}) — ключ переиспользован ({@code alerts.retention.days}). */
    @Min(0) @Max(3650)
    private Integer alertDays;

    /** Артефакты удалённой поддержки — ключ переиспользован ({@code artifacts.retention.days}). */
    @Min(0) @Max(365)
    private Integer artifactDays;

    /** Записи о сессиях удалённого управления — ключ переиспользован. */
    @Min(0) @Max(3650)
    private Integer remoteSessionDays;

    /**
     * Отозванные/просроченные refresh-токены панели ({@code refresh_tokens}, V35).
     *
     * <p>Хранить долго не нужно: после ротации или выхода запись бесполезна, но короткий
     * срок оправдан — по ней разбирают инцидент повторного использования токена.
     */
    @Min(0) @Max(3650)
    private Integer refreshTokenDays;

    /** История изменений «Настроек приложений» ({@code device_app_settings_history}, V54). */
    @Min(0) @Max(3650)
    private Integer appSettingsHistoryDays;

    /**
     * Завершённые команды устройств ({@code commands}, Этап 2 рассылки сообщений).
     *
     * <p><b>Зачем.</b> Таблица команд не ротировалась вовсе: одна рассылка на 20 000 устройств
     * добавляет 20 000 строк. Удаляются только <b>терминальные</b> статусы (доставлено/показано/
     * подтверждено/сбой/просрочено) — {@code PENDING} не трогается, команда ещё ждёт устройство.
     */
    @Min(0) @Max(3650)
    private Integer commandDays;

    /** История рассылок сообщений администратора ({@code messages}, V56). */
    @Min(0) @Max(3650)
    private Integer messageDays;
}
