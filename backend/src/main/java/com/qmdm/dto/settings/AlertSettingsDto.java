package com.qmdm.dto.settings;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * Настройки оповещений (раздел «Настройки»): <b>несекретные</b> параметры каналов.
 *
 * <p><b>Что здесь и чего здесь нет.</b> В БД и в этом DTO хранятся только флаги
 * включения, получатели e-mail и срок хранения. Адрес webhook и доступы SMTP
 * <b>не</b> возвращаются и <b>не</b> принимаются: webhook URL часто содержит токен
 * (Slack/Mattermost/собственный эндпоинт), а SMTP-пароль — прямой секрет. Они
 * задаются только переменными окружения ({@code 04-security-mdm.md} §4).
 *
 * <p>Факт наличия webhook-адреса сообщается отдельным булевым полем
 * ({@link #webhookConfigured}), чтобы администратор понимал, сработает ли канал,
 * не видя самого адреса.
 */
@Data
public class AlertSettingsDto {

    /** Включена ли оценка геозон (при выключении оповещения не создаются). */
    private Boolean geofenceEnabled = true;

    /**
     * Оповещать ли об изменениях «Настроек приложений» на устройстве (№45.3).
     * По умолчанию <b>выключено</b>: иначе новый контур сразу получил бы поток оповещений.
     */
    private Boolean appSettingsEnabled = false;

    /** Включена ли отправка на webhook. */
    private Boolean webhookEnabled = false;

    /**
     * Настроен ли webhook (адрес задан в окружении). Только чтение: значение
     * вычисляется на сервере, присланное игнорируется.
     */
    private Boolean webhookConfigured;

    /** Включена ли отправка по e-mail. */
    private Boolean emailEnabled = false;

    /**
     * Настроена ли отправка e-mail (SMTP-хост задан в окружении). Только чтение.
     */
    private Boolean emailConfigured;

    /** Получатели e-mail. Не секрет, но персональные данные — наружу только админам. */
    @Size(max = 50, message = "Получателей: не более 50")
    private List<String> emailRecipients;

    /** Срок хранения оповещений, дни ({@code 0} — не удалять автоматически). */
    @Min(value = 0, message = "Срок хранения: от 0 до 3650 дней")
    @Max(value = 3650, message = "Срок хранения: от 0 до 3650 дней")
    private Integer retentionDays = 90;
}
