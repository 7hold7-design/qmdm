package com.qmdm.service.profile;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Виды <b>коллекций</b> профиля (Phase 3) и правила их идентичности.
 *
 * <p><b>Зачем реестр.</b> Для каждого вида нужно знать: как он называется в панели, из каких полей
 * складывается <b>ключ идентичности</b> (по нему элемент профиля перекрывает элемент конфигурации)
 * и что в payload обязательно. Без этого «добавить приложение» молча дублировало бы запись, а
 * исключение не находило бы цель.
 *
 * <p>Ключ идентичности совпадает с тем, что делает элемент конфигурации однозначным: приложение —
 * по {@code pkg}, файл — по {@code path}, APN — по {@code entryName}, действие — по
 * {@code action + packageId}, настройка приложения — по {@code packageId + name}.
 *
 * <p>Класс чистый (без Spring и БД) — проверяется {@code ProfileCollectionRegistryTest}.
 */
public final class ProfileCollectionRegistry {

    /** Вид коллекции. Строковое имя — часть контракта (панель и API): не переименовывать. */
    public enum Kind {
        APPLICATIONS("Приложения", "packageId приложения (pkg)"),
        FILES("Файлы", "путь на устройстве"),
        APN("Точки доступа (APN)", "имя записи (entryName)"),
        ACTIONS("Действия", "действие и packageId"),
        APPLICATION_SETTINGS("Настройки приложений", "packageId и имя настройки");

        private final String label;
        private final String identityHint;

        Kind(String label, String identityHint) {
            this.label = label;
            this.identityHint = identityHint;
        }

        public String label() {
            return label;
        }

        public String identityHint() {
            return identityHint;
        }
    }

    /** Стратегия профиля для вида: как элементы профиля сочетаются с элементами конфигурации. */
    public enum Strategy {
        /** Добавить к базовым (одноимённый элемент переопределяется профилем). */
        ADD,
        /** Исключить из базовых элементы с указанными ключами (payload не нужен). */
        EXCLUDE,
        /** Заменить базу целиком: остаются только элементы профиля. */
        REPLACE
    }

    /** Предел элементов на вид в одном профиле (недоверенный ввод — §2 {@code 04-security-mdm.md}). */
    public static final int MAX_ITEMS_PER_KIND = 200;

    private static final String PACKAGE_ID_PATTERN = "^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$";

    private ProfileCollectionRegistry() {
    }

    public static List<Kind> allKinds() {
        return List.of(Kind.values());
    }

    public static Optional<Kind> find(String kind) {
        if (kind == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(Kind.valueOf(kind.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public static Optional<Strategy> findStrategy(String strategy) {
        if (strategy == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(Strategy.valueOf(strategy.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** APN несут учётные данные точки доступа — как и {@code apnOverrideEnabled}, это опасный вид. */
    public static boolean isDangerous(Kind kind) {
        return kind == Kind.APN;
    }

    /**
     * Ключ идентичности элемента по payload.
     *
     * @return ключ либо {@code null}, если обязательные поля не заполнены
     */
    public static String itemKey(Kind kind, Map<String, Object> payload) {
        if (payload == null) {
            return null;
        }
        return switch (kind) {
            case APPLICATIONS -> text(payload, "pkg");
            case FILES -> text(payload, "path");
            case APN -> text(payload, "entryName");
            case ACTIONS -> join(text(payload, "action"), text(payload, "packageId"));
            case APPLICATION_SETTINGS -> join(text(payload, "packageId"), text(payload, "name"));
        };
    }

    /** Значение строкового поля payload (обрезанное); {@code null} — нет или не строка. */
    static String text(Map<String, Object> payload, String field) {
        Object value = payload.get(field);
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    /** Склейка частей ключа через «|»; пустые части отбрасываются. */
    static String join(String... parts) {
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (part == null || part.isBlank()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('|');
            }
            builder.append(part);
        }
        return builder.length() == 0 ? null : builder.toString();
    }

    /**
     * Проверка payload элемента (недоверенный ввод).
     *
     * @return {@code null}, если элемент допустим; иначе — причина отказа словами
     */
    public static String validatePayload(Kind kind, Map<String, Object> payload) {
        if (payload == null || payload.isEmpty()) {
            return "Элемент «" + kind.label() + "»: не задан";
        }
        String key = itemKey(kind, payload);
        if (key == null || key.isBlank()) {
            return "Элемент «" + kind.label() + "»: не удалось определить " + kind.identityHint();
        }
        if (key.length() > 255) {
            return "Элемент «" + kind.label() + "»: ключ длиннее 255 символов";
        }
        return switch (kind) {
            case APPLICATIONS -> {
                String pkg = text(payload, "pkg");
                yield pkg != null && pkg.matches(PACKAGE_ID_PATTERN)
                        ? null : "Приложение: packageId в формате kz.company.app";
            }
            case FILES -> {
                String path = text(payload, "path");
                yield path != null && !path.contains("..")
                        ? null : "Файл: путь обязателен и не должен содержать «..»";
            }
            case APN -> {
                String entry = text(payload, "entryName");
                yield entry != null && entry.length() <= 64
                        ? null : "APN: имя записи обязательно (до 64 символов)";
            }
            case ACTIONS -> {
                String action = text(payload, "action");
                yield action != null ? null : "Действие: укажите action";
            }
            case APPLICATION_SETTINGS -> {
                String pkg = text(payload, "packageId");
                String name = text(payload, "name");
                yield pkg != null && pkg.matches(PACKAGE_ID_PATTERN) && name != null
                        ? null : "Настройка приложения: нужны packageId (формат kz.company.app) и имя";
            }
        };
    }
}
