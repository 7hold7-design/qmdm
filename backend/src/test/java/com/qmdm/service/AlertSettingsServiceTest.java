package com.qmdm.service;

import com.qmdm.dto.settings.AlertSettingsDto;
import com.qmdm.model.AppSetting;
import com.qmdm.repository.AppSettingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * Тесты настроек оповещений (B2).
 *
 * <p><b>Что здесь важнее всего.</b> Получатели e-mail приходят от администратора и
 * попадают в SMTP-заголовок письма. Значит, адрес — <b>недоверенный ввод</b>: перевод
 * строки, запятая или точка с запятой в нём означали бы подмешивание дополнительных
 * получателей (заголовочная инъекция). Тесты фиксируют, что такие значения
 * отбрасываются, а не «как-нибудь» проходят дальше ({@code 04-security-mdm.md} §2).
 */
@ExtendWith(MockitoExtension.class)
class AlertSettingsServiceTest {

    @Mock
    private AppSettingRepository repository;

    private AlertSettingsService service;

    @BeforeEach
    void setUp() {
        service = new AlertSettingsService(repository);
        // lenient: часть тестов переопределяет чтение ключей или работает только с окружением,
        // поэтому общие заглушки не должны считаться «лишними».
        lenient().when(repository.findById(anyString())).thenReturn(Optional.empty());
        lenient().when(repository.save(any(AppSetting.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private AppSetting settings(String key, String value) {
        AppSetting s = new AppSetting();
        s.setKey(key);
        s.setValue(value);
        return s;
    }

    @Test
    @DisplayName("Валидные адреса сохраняются, дубликаты убираются")
    void keepsValidRecipientsAndDeduplicates() {
        AlertSettingsDto request = new AlertSettingsDto();
        request.setEmailRecipients(List.of("ops@example.com", "ops@example.com", "admin@example.kz"));

        AlertSettingsDto saved = service.update(request);

        assertEquals(List.of("ops@example.com", "admin@example.kz"), saved.getEmailRecipients());
    }

    @Test
    @DisplayName("Адрес с переводом строки отбрасывается (защита от заголовочной инъекции)")
    void rejectsHeaderInjection() {
        AlertSettingsDto request = new AlertSettingsDto();
        request.setEmailRecipients(List.of("bad@example.com\nBcc: attacker@evil.com", "ok@example.com"));

        AlertSettingsDto saved = service.update(request);

        assertEquals(List.of("ok@example.com"), saved.getEmailRecipients());
    }

    @Test
    @DisplayName("Список через запятую разбирается, мусор отбрасывается")
    void splitsCommaSeparatedList() {
        AlertSettingsDto request = new AlertSettingsDto();
        request.setEmailRecipients(List.of("a@example.com,b@example.com, not-an-email, c@example.com"));

        AlertSettingsDto saved = service.update(request);

        assertEquals(List.of("a@example.com", "b@example.com", "c@example.com"), saved.getEmailRecipients());
    }

    @Test
    @DisplayName("Адрес без домена верхнего уровня и с двумя @ отбрасывается")
    void rejectsMalformedAddresses() {
        AlertSettingsDto request = new AlertSettingsDto();
        request.setEmailRecipients(List.of("nodot@localhost", "two@@example.com", "trailing@example."));

        AlertSettingsDto saved = service.update(request);

        assertTrue(saved.getEmailRecipients().isEmpty(), "ни один адрес не должен пройти");
    }

    @Test
    @DisplayName("Наличие webhook/SMTP определяется окружением, а не присылаемым значением")
    void secretPresenceComesFromEnvironment() {
        // Клиент пытается «убедить» сервер, что канал настроен — но значение игнорируется.
        AlertSettingsDto request = new AlertSettingsDto();
        request.setWebhookConfigured(true);
        request.setEmailConfigured(true);

        AlertSettingsDto saved = service.update(request);

        assertFalse(saved.getWebhookConfigured(), "адрес webhook не задан в окружении");
        assertFalse(saved.getEmailConfigured(), "SMTP-хост не задан в окружении");
    }

    @Test
    @DisplayName("Признак настройки webhook появляется только при заданном адресе окружения")
    void webhookConfiguredWhenUrlPresent() {
        ReflectionTestUtils.setField(service, "webhookUrl", "https://hooks.example.com/secret-token");

        AlertSettingsDto saved = service.getSettings();

        assertTrue(saved.getWebhookConfigured());
    }

    @Test
    @DisplayName("Флаги включения читаются из БД")
    void readsFlagsFromDatabase() {
        when(repository.findById(AlertSettingsService.KEY_GEOFENCE_ENABLED))
                .thenReturn(Optional.of(settings(AlertSettingsService.KEY_GEOFENCE_ENABLED, "false")));
        when(repository.findById(AlertSettingsService.KEY_EMAIL_ENABLED))
                .thenReturn(Optional.of(settings(AlertSettingsService.KEY_EMAIL_ENABLED, "true")));

        assertFalse(service.isGeofenceEnabled());
        AlertSettingsDto dto = service.getSettings();
        assertTrue(dto.getEmailEnabled());
    }

    @Test
    @DisplayName("Битое значение срока хранения не ломает раздел — отдаётся дефолт 90")
    void brokenRetentionFallsBackToDefault() {
        when(repository.findById(AlertSettingsService.KEY_RETENTION_DAYS))
                .thenReturn(Optional.of(settings(AlertSettingsService.KEY_RETENTION_DAYS, "not-a-number")));

        assertEquals(90, service.getSettings().getRetentionDays());
    }
}
