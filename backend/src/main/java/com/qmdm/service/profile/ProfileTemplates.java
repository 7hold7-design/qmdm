package com.qmdm.service.profile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Готовые <b>шаблоны профилей</b> (Phase 3): типовые задачи, которые иначе собирались бы вручную
 * (и с ошибками — например, забытое обязательное поле киоска).
 *
 * <p>Шаблон — только данные: он наполняет форму/создаёт профиль обычным путём, поэтому все правила
 * (белый список полей, опасные поля только на уровне устройства, ADMIN + подтверждение) действуют
 * без исключений.
 *
 * <p>Класс чистый (без Spring и БД) — проверяется {@code ProfileTemplatesTest}.
 */
public final class ProfileTemplates {

    /** Один шаблон: ключ, название, описание (что решает), поля и признак опасности. */
    public record Template(String key, String name, String description, Map<String, String> settings,
                           boolean dangerous) {
    }

    private static final List<Template> TEMPLATES = build();

    private ProfileTemplates() {
    }

    public static List<Template> all() {
        return TEMPLATES;
    }

    public static Optional<Template> find(String key) {
        if (key == null) {
            return Optional.empty();
        }
        return TEMPLATES.stream()
                .filter(template -> template.key().equalsIgnoreCase(key.trim()))
                .findFirst();
    }

    private static List<Template> build() {
        List<Template> templates = new ArrayList<>();

        templates.add(new Template("always-on-screen", "Киоск: экран всегда включён",
                "Экран не гаснет, пока устройство на зарядке (системная настройка под Device Owner)",
                Map.of("kioskScreenOn", "true"), false));

        templates.add(new Template("transport-location", "Транспорт: частые фиксы",
                "Опрос геолокации чаще базового, только GPS-провайдер, минимальное смещение 50 м",
                ordered(Map.of(
                        "locationIntervalSec", "30",
                        "locationMinDistanceM", "50",
                        "gpsOnly", "true")), false));

        templates.add(new Template("block-unlisted-apps", "Запрет приложений вне списка",
                "Устройство возвращает пользователя на лаунчер при запуске постороннего приложения "
                        + "(требует разрешения «Показывать поверх других окон» и accessibility-сервиса)",
                Map.of("blockUnlistedApps", "true"), false));

        templates.add(new Template("retain-logs-30", "Хранить логи дольше (30 дней)",
                "Срок хранения логов устройства для этой группы/устройства — 30 дней",
                Map.of("logRetentionDays", "30"), false));

        templates.add(new Template("strict-security", "Строгий режим безопасности (опасный)",
                "Требовать шифрование, запретить USB-носители и передачу файлов, сложный пароль экрана, "
                        + "запретить снимки экрана. Опасные поля: только на отдельное устройство, "
                        + "нужны права администратора и подтверждение",
                ordered(Map.of(
                        "requireEncryption", "true",
                        "restrictions", "no_usb_file_transfer,no_physical_media",
                        "passwordMode", "strong",
                        "passwordMinLength", "8",
                        "disableScreenshots", "true")), true));

        return List.copyOf(templates);
    }

    /** Порядок полей в шаблоне — как в форме (Map.of порядок не гарантирует). */
    private static Map<String, String> ordered(Map<String, String> values) {
        return new LinkedHashMap<>(values);
    }
}
