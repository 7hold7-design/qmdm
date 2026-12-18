package com.qmdm.service.alert;

import com.qmdm.model.Alert;
import com.qmdm.service.AlertSettingsService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Доставка оповещений во внешние каналы: webhook и e-mail (B2).
 *
 * <p><b>Что здесь и почему так.</b> Оповещения нужны не только в панели: администратор
 * должен узнать о выходе устройства из зоны, даже не открывая браузер. Решение владельца
 * (2026-11-16) — каналы «UI + webhook + email».
 *
 * <p><b>Секреты только из окружения</b> ({@code 04-security-mdm.md} §4):
 * <ul>
 *   <li>адрес webhook — {@code QMDM_ALERT_WEBHOOK_URL} (часто содержит токен доступа);</li>
 *   <li>SMTP-доступы — {@code QMDM_ALERT_SMTP_*}. Никаких значений в БД/логах.</li>
 * </ul>
 *
 * <p><b>Доставка асинхронна и не критична.</b> Метод помечен {@link Async}:
 * недоступность Slack или SMTP не должна задерживать приём координат от устройства
 * и откатывать транзакцию. Ошибки логируются (без значений адреса/секретов), но не
 * пробрасываются — по аналогии с {@code AuditService} и {@code DomainEventPublisher}.
 *
 * <p><b>Порядок вызова:</b> после коммита (см. {@code GeofenceMonitorService} →
 * {@code AlertService.create}) — иначе внешний получатель мог бы узнать об оповещении,
 * которое затем откатится.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlertChannelService {

    /** Таймаут внешних вызовов: оповещение не должно «висеть» минутами. */
    static final Duration HTTP_TIMEOUT = Duration.ofSeconds(10);

    private final AlertSettingsService settingsService;
    /** JavaMailSender появляется только при заданном {@code spring.mail.host} — берём лениво. */
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    /** Сериализация тела webhook (тот же ObjectMapper, что и в REST-слое). */
    private final ObjectMapper objectMapper;

    /**
     * Отправляет оповещение во включённые внешние каналы.
     *
     * @param alert созданное оповещение (секретов в теле нет)
     */
    @Async
    public void dispatch(Alert alert) {
        if (alert == null) return;

        AlertChannelConfig config;
        try {
            config = settingsService.buildChannelConfig();
        } catch (Exception ex) {
            log.warn("Failed to read alert channel settings: {}", ex.getMessage());
            return;
        }

        if (config.isWebhookEnabled() && config.isWebhookConfigured()) {
            sendWebhook(alert, settingsService.webhookUrl());
        }
        if (config.isEmailEnabled() && config.isEmailConfigured() && config.hasEmailRecipients()) {
            sendEmail(alert, config.getEmailRecipients());
        }
    }

    // ================= Webhook =================

    /**
     * POST с компактным JSON-телом оповещения.
     *
     * <p>Тело содержит только идентификаторы, тип и координаты — ни устройство, ни
     * панель не передают сюда секретов ({@code 04-security-mdm.md} §7). Значение адреса
     * в лог не пишется даже при ошибке: он может содержать токен.
     */
    private void sendWebhook(Alert alert, String url) {
        if (!isHttpUrl(url)) {
            log.warn("Alert webhook skipped: configured URL is not http(s)");
            return;
        }
        try {
            String body = buildPayload(alert);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url.trim()))
                    .timeout(HTTP_TIMEOUT)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<Void> response = HttpClient.newBuilder()
                    .connectTimeout(HTTP_TIMEOUT)
                    .build()
                    .send(request, HttpResponse.BodyHandlers.discarding());

            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                log.info("Alert sent to webhook: alertId={} type={} status={}",
                        alert.getId(), alert.getType(), response.statusCode());
            } else {
                log.warn("Alert webhook responded with status {}", response.statusCode());
            }
        } catch (Exception ex) {
            // Адрес не выводим: он может содержать токен.
            log.warn("Failed to send alert {} to webhook: {}", alert.getId(), ex.getMessage());
        }
    }

    /** Тело webhook: плоский JSON без вложенности (совместимо с Slack/Mattermost-интеграциями). */
    private String buildPayload(Alert alert) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("alertId", alert.getId());
        payload.put("type", alert.getType());
        payload.put("severity", alert.getSeverity());
        payload.put("deviceId", alert.getDeviceId());
        payload.put("geofenceId", alert.getGeofenceId());
        payload.put("geofenceName", alert.getGeofenceName());
        payload.put("message", alert.getMessage());
        payload.put("lat", alert.getLat());
        payload.put("lon", alert.getLon());
        payload.put("ts", alert.getTs());
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            // Фоллбэк: не сериализовалось — шлём минимально достаточный JSON.
            return "{\"alertId\":" + alert.getId() + ",\"type\":\"" + alert.getType() + "\"}";
        }
    }

    private static boolean isHttpUrl(String url) {
        if (url == null) return false;
        String trimmed = url.trim();
        return trimmed.startsWith("http://") || trimmed.startsWith("https://");
    }

    // ================= E-mail =================

    /**
     * Письмо о событии геозоны.
     *
     * <p>{@code JavaMailSender} берётся лениво ({@link ObjectProvider}): при пустом
     * {@code spring.mail.host} автоконфигурация его не создаёт, и обращение к бину
     * уронило бы контекст. Отсутствие бина — не ошибка, а «канал не настроен».
     */
    private void sendEmail(Alert alert, List<String> recipients) {
        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null) {
            log.warn("Alert e-mail skipped: mail sender is not configured (QMDM_ALERT_SMTP_HOST is empty)");
            return;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setTo(recipients.toArray(new String[0]));
            message.setSubject(buildSubject(alert));
            message.setText(buildBody(alert));
            sender.send(message);
            log.info("Alert sent by e-mail: alertId={} type={} recipients={}",
                    alert.getId(), alert.getType(), recipients.size());
        } catch (Exception ex) {
            log.warn("Failed to send alert {} by e-mail: {}", alert.getId(), ex.getMessage());
        }
    }

    private String buildSubject(Alert alert) {
        if (Alert.TYPE_APP_SETTING_CHANGED.equals(alert.getType())) {
            return "MDM: изменение настройки приложения — " + alert.getDeviceId();
        }
        String prefix = Alert.TYPE_GEOFENCE_EXIT.equals(alert.getType())
                ? "MDM: выход из зоны"
                : "MDM: вход в зону";
        return prefix + " — " + (alert.getGeofenceName() == null ? "без названия" : alert.getGeofenceName());
    }

    /** Тело письма: без секретов, только контекст события ({@code 04-security-mdm.md} §7). */
    private String buildBody(Alert alert) {
        StringBuilder sb = new StringBuilder();
        sb.append(alert.getMessage() == null ? "Оповещение MDM" : alert.getMessage()).append("\n\n");
        sb.append("Устройство: ").append(alert.getDeviceId()).append('\n');
        sb.append("Тип: ").append(alert.getType()).append('\n');
        sb.append("Важность: ").append(alert.getSeverity()).append('\n');
        if (alert.getLat() != null && alert.getLon() != null) {
            sb.append("Координаты: ").append(alert.getLat()).append(", ").append(alert.getLon()).append('\n');
        }
        if (alert.getTs() != null) {
            sb.append("Время на устройстве: ").append(alert.getTs()).append(" (epoch ms)").append('\n');
        }
        if (alert.getId() != null) {
            sb.append("\nОткрыть в панели: оповещение №").append(alert.getId()).append('\n');
        }
        return sb.toString();
    }
}
