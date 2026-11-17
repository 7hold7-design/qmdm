package com.qmdm.service.alert;

import lombok.Data;

import java.util.List;

/**
 * Конфигурация каналов доставки оповещений (B2) — результат чтения
 * {@code app_settings} и переменных окружения.
 *
 * <p><b>Разделение источников принципиально</b> ({@code 04-security-mdm.md} §4):
 * <ul>
 *   <li>несекретные флаги, получатели e-mail и срок хранения — из БД ({@code app_settings}),
 *       чтобы администратор мог менять их из панели без перезапуска;</li>
 *   <li>webhook URL и SMTP-доступы — <b>только из окружения</b>: webhook часто содержит
 *       токен доступа, а SMTP-пароль — прямой секрет. В БД и в REST-ответах их нет.</li>
 * </ul>
 *
 * <p>{@code webhookConfigured}/{@code emailConfigured} сообщают панели, настроен ли канал
 * фактически, не раскрывая самих значений.
 */
@Data
public class AlertChannelConfig {

    /** Оценивать геозоны и создавать оповещения. */
    private boolean geofenceEnabled = true;

    /** Отправлять оповещения на webhook. */
    private boolean webhookEnabled = false;

    /** Адрес webhook задан в окружении (значение наружу не отдаётся). */
    private boolean webhookConfigured = false;

    /** Отправлять оповещения по e-mail. */
    private boolean emailEnabled = false;

    /** SMTP-хост задан в окружении. */
    private boolean emailConfigured = false;

    /** Получатели e-mail (не секрет; персональные данные сотрудников). */
    private List<String> emailRecipients = List.of();

    /** Срок хранения оповещений, дни ({@code 0} — не удалять автоматически). */
    private int retentionDays = 90;

    /** Активен ли какой-либо внешний канал (webhook/e-mail) — влияет на логи. */
    public boolean anyExternalChannel() {
        return (webhookEnabled && webhookConfigured) || (emailEnabled && emailConfigured);
    }

    /** Есть ли получатели для e-mail. */
    public boolean hasEmailRecipients() {
        return emailRecipients != null && !emailRecipients.isEmpty();
    }
}
