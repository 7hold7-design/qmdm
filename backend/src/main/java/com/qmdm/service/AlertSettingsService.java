package com.qmdm.service;

import com.qmdm.dto.settings.AlertSettingsDto;
import com.qmdm.model.AppSetting;
import com.qmdm.repository.AppSettingRepository;
import com.qmdm.service.alert.AlertChannelConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Настройки оповещений (B2): несекретные параметры из {@code app_settings}
 * плюс сведения о том, заданы ли секретные параметры окружения.
 *
 * <p><b>Границы.</b> Здесь читаются/пишутся только НЕсекретные значения — флаги
 * включения, получатели e-mail, срок хранения. Адрес webhook и SMTP-доступы приходят
 * из окружения ({@code QMDM_ALERT_WEBHOOK_URL}, {@code QMDM_ALERT_SMTP_*}) и в БД не
 * попадают: webhook URL обычно сам является секретом (содержит токен), а SMTP-пароль —
 * прямой секрет ({@code 04-security-mdm.md} §4).
 *
 * <p>Панели сообщается лишь <b>факт</b> настройки канала
 * ({@code webhookConfigured}/{@code emailConfigured}) — иначе администратор не поймёт,
 * почему оповещения «не приходят», не имея возможности сверить адрес.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlertSettingsService {

    /** Включена ли оценка геозон. */
    public static final String KEY_GEOFENCE_ENABLED = "alerts.geofence.enabled";
    /** Включена ли отправка на webhook. */
    public static final String KEY_WEBHOOK_ENABLED = "alerts.webhook.enabled";
    /** Включена ли отправка по e-mail. */
    public static final String KEY_EMAIL_ENABLED = "alerts.email.enabled";
    /** Получатели e-mail (CSV). */
    public static final String KEY_EMAIL_RECIPIENTS = "alerts.email.recipients";
    /** Срок хранения оповещений (дни). */
    public static final String KEY_RETENTION_DAYS = "alerts.retention.days";
    /** Оповещать ли об изменениях «Настроек приложений» (№45.3). */
    public static final String KEY_APP_SETTINGS_ENABLED = "alerts.app.settings.enabled";

    /** Максимум получателей (защита от случайной рассылки «на весь отдел»). */
    static final int MAX_RECIPIENTS = 50;

    private final AppSettingRepository repository;

    /** Адрес webhook — только из окружения; значение наружу не отдаётся. */
    @Value("${QMDM_ALERT_WEBHOOK_URL:}")
    private String webhookUrl;

    /** SMTP-хост — только из окружения (признак настроенного e-mail-канала). */
    @Value("${spring.mail.host:}")
    private String mailHost;

    /** Текущие настройки для панели (секреты не раскрываются — только их наличие). */
    @Transactional(readOnly = true)
    public AlertSettingsDto getSettings() {
        AlertSettingsDto dto = new AlertSettingsDto();
        dto.setGeofenceEnabled(readBoolean(KEY_GEOFENCE_ENABLED, true));
        dto.setAppSettingsEnabled(readBoolean(KEY_APP_SETTINGS_ENABLED, false));
        dto.setWebhookEnabled(readBoolean(KEY_WEBHOOK_ENABLED, false));
        dto.setEmailEnabled(readBoolean(KEY_EMAIL_ENABLED, false));
        dto.setEmailRecipients(readRecipients());
        dto.setRetentionDays(readInt(KEY_RETENTION_DAYS, 90));
        dto.setWebhookConfigured(notBlank(webhookUrl));
        dto.setEmailConfigured(notBlank(mailHost));
        return dto;
    }

    /** Быстрая проверка для горячего пути (приём координат — вызывается на каждую точку). */
    @Transactional(readOnly = true)
    public boolean isGeofenceEnabled() {
        return readBoolean(KEY_GEOFENCE_ENABLED, true);
    }

    /** Быстрая проверка для потока отчёта устройства: оповещать ли об изменениях настроек (№45.3). */
    @Transactional(readOnly = true)
    public boolean isAppSettingsEnabled() {
        return readBoolean(KEY_APP_SETTINGS_ENABLED, false);
    }

    /** Полная конфигурация каналов для сервиса доставки. */
    @Transactional(readOnly = true)
    public AlertChannelConfig buildChannelConfig() {
        AlertChannelConfig config = new AlertChannelConfig();
        config.setGeofenceEnabled(readBoolean(KEY_GEOFENCE_ENABLED, true));
        config.setWebhookEnabled(readBoolean(KEY_WEBHOOK_ENABLED, false));
        config.setEmailEnabled(readBoolean(KEY_EMAIL_ENABLED, false));
        config.setEmailRecipients(readRecipients());
        config.setRetentionDays(readInt(KEY_RETENTION_DAYS, 90));
        config.setWebhookConfigured(notBlank(webhookUrl));
        config.setEmailConfigured(notBlank(mailHost));
        return config;
    }

    /** Адрес webhook (для сервиса доставки; в DTO и ответы панели не попадает). */
    public String webhookUrl() {
        return webhookUrl;
    }

    /**
     * Сохраняет несекретные настройки оповещений.
     *
     * <p>Секретные поля ({@code webhookConfigured}/{@code emailConfigured}) и адреса
     * каналов не принимаются: они вычисляются сервером из окружения.
     */
    @Transactional
    public AlertSettingsDto update(AlertSettingsDto request) {
        AlertSettingsDto current = getSettings();

        boolean geofenceEnabled = pick(request.getGeofenceEnabled(), current.getGeofenceEnabled());
        boolean appSettingsEnabled = pick(request.getAppSettingsEnabled(), current.getAppSettingsEnabled());
        boolean webhookEnabled = pick(request.getWebhookEnabled(), current.getWebhookEnabled());
        boolean emailEnabled = pick(request.getEmailEnabled(), current.getEmailEnabled());
        List<String> recipients = sanitizeRecipients(request.getEmailRecipients());
        int retention = request.getRetentionDays() != null && request.getRetentionDays() >= 0
                ? request.getRetentionDays() : current.getRetentionDays();

        save(KEY_GEOFENCE_ENABLED, String.valueOf(geofenceEnabled),
                "Включена ли оценка геозон и создание оповещений");
        save(KEY_APP_SETTINGS_ENABLED, String.valueOf(appSettingsEnabled),
                "Оповещать ли об изменениях «Настроек приложений» (№45.3)");
        save(KEY_WEBHOOK_ENABLED, String.valueOf(webhookEnabled),
                "Включена ли отправка оповещений на webhook (адрес — только из окружения)");
        save(KEY_EMAIL_ENABLED, String.valueOf(emailEnabled),
                "Включена ли отправка оповещений по e-mail (SMTP-доступы — только из окружения)");
        save(KEY_EMAIL_RECIPIENTS, String.join(",", recipients),
                "Получатели оповещений по e-mail (через запятую). Не секрет");
        save(KEY_RETENTION_DAYS, String.valueOf(retention),
                "Срок хранения оповещений (дни). 0 — не удалять автоматически");

        log.info("Alert settings updated: geofence={} appSettings={} webhook={} email={} recipients={}",
                geofenceEnabled, appSettingsEnabled, webhookEnabled, emailEnabled, recipients.size());

        // Возвращаем именно сохранённые значения (а не результат повторного чтения):
        // ответ панели не должен зависеть от кэша/флеша и совпадать с тем, что принято.
        AlertSettingsDto saved = new AlertSettingsDto();
        saved.setGeofenceEnabled(geofenceEnabled);
        saved.setAppSettingsEnabled(appSettingsEnabled);
        saved.setWebhookEnabled(webhookEnabled);
        saved.setEmailEnabled(emailEnabled);
        saved.setEmailRecipients(recipients);
        saved.setRetentionDays(retention);
        saved.setWebhookConfigured(notBlank(webhookUrl));
        saved.setEmailConfigured(notBlank(mailHost));
        return saved;
    }

    /** Описание настроек для аудита — без секретов и без адреса webhook. */
    public Map<String, Object> describe(AlertSettingsDto dto) {
        return Map.of(
                "geofenceEnabled", dto.getGeofenceEnabled() != null && dto.getGeofenceEnabled(),
                "appSettingsEnabled", dto.getAppSettingsEnabled() != null && dto.getAppSettingsEnabled(),
                "webhookEnabled", dto.getWebhookEnabled() != null && dto.getWebhookEnabled(),
                "emailEnabled", dto.getEmailEnabled() != null && dto.getEmailEnabled(),
                "recipientCount", dto.getEmailRecipients() == null ? 0 : dto.getEmailRecipients().size(),
                "retentionDays", dto.getRetentionDays() == null ? 0 : dto.getRetentionDays());
    }

    // ================= Чтение/запись значений =================

    private static boolean pick(Boolean requested, boolean current) {
        return requested != null ? requested : current;
    }

    private boolean readBoolean(String key, boolean fallback) {
        return repository.findById(key)
                .map(AppSetting::getValue)
                .filter(v -> v != null && !v.isBlank())
                .map(v -> Boolean.parseBoolean(v.trim()))
                .orElse(fallback);
    }

    private int readInt(String key, int fallback) {
        try {
            return repository.findById(key)
                    .map(AppSetting::getValue)
                    .filter(v -> v != null && !v.isBlank())
                    .map(v -> Integer.parseInt(v.trim()))
                    .filter(v -> v >= 0 && v <= 3650)
                    .orElse(fallback);
        } catch (NumberFormatException ex) {
            // Битое значение в БД не должно ломать раздел настроек — отдаём дефолт.
            log.warn("Invalid integer value for setting {}: fallback to {}", key, fallback);
            return fallback;
        }
    }

    /** Получатели из БД (CSV) с отсечением пустых значений. */
    private List<String> readRecipients() {
        return repository.findById(KEY_EMAIL_RECIPIENTS)
                .map(AppSetting::getValue)
                .map(this::sanitizeRecipientsText)
                .orElseGet(List::of);
    }

    private List<String> sanitizeRecipients(List<String> raw) {
        if (raw == null) return List.of();
        List<String> cleaned = new ArrayList<>();
        for (String value : raw) {
            if (value == null) continue;
            for (String part : value.split(",")) {
                String address = part.trim();
                if (address.isEmpty()) continue;
                if (!isValidEmail(address)) {
                    log.warn("Rejected alert recipient: not a valid e-mail address");
                    continue;
                }
                if (!cleaned.contains(address)) cleaned.add(address);
                if (cleaned.size() >= MAX_RECIPIENTS) return cleaned;
            }
        }
        return cleaned;
    }

    private List<String> sanitizeRecipientsText(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        return sanitizeRecipients(Arrays.asList(csv.split(",")));
    }

    /**
     * Мягкая проверка адреса. Строгая валидация RFC не нужна: адрес нигде не
     * подставляется в SQL/команды, а лишь передаётся SMTP-серверу. Задача — отсечь
     * явные опечатки и попытки заголовочной инъекции (перевод строки/запятая в адресе).
     */
    private boolean isValidEmail(String address) {
        if (address.length() > 254) return false;
        if (address.contains(" ") || address.contains("\n") || address.contains("\r")
                || address.contains(",") || address.contains(";")) {
            return false;
        }
        int at = address.indexOf('@');
        if (at <= 0 || at != address.lastIndexOf('@')) return false;
        String domain = address.substring(at + 1);
        return domain.contains(".") && !domain.startsWith(".") && !domain.endsWith(".");
    }

    private void save(String key, String value, String description) {
        AppSetting setting = repository.findById(key).orElseGet(() -> {
            AppSetting created = new AppSetting();
            created.setKey(key);
            return created;
        });
        setting.setValue(value);
        setting.setDescription(description);
        setting.setUpdatedAt(OffsetDateTime.now());
        repository.save(setting);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
