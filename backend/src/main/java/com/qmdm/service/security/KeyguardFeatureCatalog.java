package com.qmdm.service.security;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import lombok.extern.slf4j.Slf4j;

/**
 * Каталог ограничений экрана блокировки (V60): имена → битовые маски
 * {@code DevicePolicyManager.KEYGUARD_DISABLE_*}.
 *
 * <p><b>Зачем каталог, а не «свободный» CSV.</b> Значение уходит в {@code setKeyguardDisabledFeatures}
 * <b>битовой маской</b>, а не строкой: неизвестное имя не даст ошибки на устройстве, но и не
 * выключит ничего — то есть панель показывала бы галочку без эффекта (тот же класс дефекта, что
 * найден 2026-12-19 в {@link com.qmdm.service.restriction.RestrictionCatalog}). Поэтому имена
 * фиксированы, а неизвестные <b>отбрасываются</b> при сохранении (в лог — без значения).
 *
 * <p><b>Значения и уровни — из первоисточников, не «по памяти»</b> (обязательно при изменении):
 * <pre>
 * javap -constants -cp platforms/android-36/android.jar android.app.admin.DevicePolicyManager  # маски
 * platforms/android-36/data/api-versions.xml        # уровни (атрибут since у поля)
 * </pre>
 * Тест-страж {@code KeyguardFeatureCatalogTest} сверяет каталог с этим набором.
 *
 * <p><b>Сознательно не входят в каталог</b> (см. тест):
 * <ul>
 *   <li>{@code KEYGUARD_DISABLE_REMOTE_INPUT} (64, deprecated с API 33) — обещать эффект нельзя;</li>
 *   <li>{@code KEYGUARD_DISABLE_FEATURES_ALL} (2147483647) — вайлдкард «всё, включая неизвестное»:
 *       администратор должен видеть, что именно выключает (и на One UI часть битов не действует);</li>
 *   <li>{@code KEYGUARD_DISABLE_FEATURES_NONE} (0) — это не функция, а «снять всё»: выражается
 *       пустым набором.</li>
 * </ul>
 */
@Slf4j
public final class KeyguardFeatureCatalog {

    /** Одна запись каталога: имя (CSV), подпись для панели, битовая маска, минимальный API. */
    public record Feature(String name, String label, int mask, int minApi) {
    }

    /** Максимальная длина CSV в БД (колонка {@code configurations.keyguard_disabled_features}). */
    public static final int MAX_CSV_LENGTH = 512;

    private static final List<Feature> FEATURES = List.of(
            new Feature("widgets_all", "Запретить виджеты на экране блокировки", 1, 17),
            new Feature("secure_camera", "Запретить камеру на экране блокировки", 2, 17),
            new Feature("secure_notifications", "Запретить уведомления на экране блокировки", 4, 21),
            new Feature("unredacted_notifications",
                    "Скрывать содержимое уведомлений (показывать без текста)", 8, 21),
            new Feature("trust_agents", "Запретить Smart Lock (доверенные агенты)", 16, 21),
            new Feature("fingerprint", "Запретить разблокировку по отпечатку", 32, 21),
            new Feature("face", "Запретить разблокировку по лицу", 128, 28),
            new Feature("iris", "Запретить разблокировку по радужке", 256, 28),
            new Feature("biometrics", "Запретить биометрию (отпечаток, лицо, радужка)", 416, 28),
            new Feature("shortcuts_all", "Запретить сочетания клавиш на экране блокировки", 512, 34)
    );

    private KeyguardFeatureCatalog() {
        // утилитный класс
    }

    /** Все записи каталога (порядок отображения в панели). */
    public static List<Feature> features() {
        return FEATURES;
    }

    /** Имена каталога (для зеркала в панели/клиенте и для тестов). */
    public static Set<String> names() {
        Set<String> names = new LinkedHashSet<>();
        for (Feature feature : FEATURES) {
            names.add(feature.name());
        }
        return names;
    }

    /**
     * Канонизация CSV: дедупликация, порядок каталога; неизвестные имена отбрасываются
     * ({@code WARN} без значения — §1.2 {@code 04-security-mdm.md}). Пустой результат → {@code null}.
     */
    public static String canonicalize(String raw) {
        Set<String> values = new LinkedHashSet<>(parse(raw));
        List<String> valid = new ArrayList<>();
        int rejected = 0;
        for (String value : values) {
            if (!isKnown(value)) {
                rejected++;
            }
        }
        for (Feature feature : FEATURES) {
            if (values.contains(feature.name())) {
                valid.add(feature.name());
            }
        }
        if (rejected > 0) {
            log.warn("Keyguard features: {} unknown value(s) dropped", rejected);
        }
        return valid.isEmpty() ? null : String.join(",", valid);
    }

    /** Причина отказа для панели/профилей: {@code null}, если значение допустимо. */
    public static String validate(String raw) {
        List<String> unknown = new ArrayList<>();
        for (String value : parse(raw)) {
            if (!isKnown(value)) {
                unknown.add(value);
            }
        }
        if (unknown.isEmpty()) {
            return null;
        }
        List<String> shown = unknown.size() > 3 ? unknown.subList(0, 3) : unknown;
        return "Поле «Ограничения экрана блокировки»: неизвестные значения: "
                + String.join(", ", shown);
    }

    /**
     * Битовая маска для указанного уровня API: берутся только записи с {@code minApi <= apiLevel}
     * (иначе на старом устройстве политика формально «не применилась» — и мы писали бы ложный
     * {@code WARN}). Неизвестные имена игнорируются.
     */
    public static int maskFor(Collection<String> rawNames, int apiLevel) {
        int mask = 0;
        if (rawNames == null) {
            return mask;
        }
        for (Feature feature : FEATURES) {
            if (feature.minApi() <= apiLevel && rawNames.contains(feature.name())) {
                mask |= feature.mask();
            }
        }
        return mask;
    }

    /** Маска для CSV-строки (та же логика, что {@link #maskFor(Collection, int)}). */
    public static int maskForCsv(String raw, int apiLevel) {
        return maskFor(new LinkedHashSet<>(parse(raw)), apiLevel);
    }

    private static boolean isKnown(String name) {
        for (Feature feature : FEATURES) {
            if (feature.name().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> parse(String raw) {
        List<String> values = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return values;
        }
        for (String part : Arrays.asList(raw.split(","))) {
            String value = part.trim();
            if (!value.isEmpty() && !values.contains(value)) {
                values.add(value);
            }
        }
        return values;
    }
}

