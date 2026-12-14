package com.qmdm.service.profile;

import com.qmdm.dto.hmdm.ServerConfig;
import com.qmdm.model.DeviceProfileAssignment.Scope;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Резолвер <b>эффективных настроек</b>: накладывает профили на конфигурацию устройства
 * и возвращает не только итог, но и <b>источник</b> каждого значения.
 *
 * <p><b>Правила приоритета (порядок разрешения конфликтов).</b>
 * <ol>
 *   <li>профиль уровня {@link Scope#DEVICE} сильнее любого группового;</li>
 *   <li>среди групповых сильнее тот, чей узел дерева <b>глубже</b> (профиль подгруппы
 *       перекрывает профиль компании);</li>
 *   <li>внутри одного уровня — поле {@code priority} (меньше = сильнее; задаётся порядком
 *       профилей в панели);</li>
 *   <li>при полном равенстве — по {@code profileId} (детерминизм: один и тот же набор данных
 *       даёт один и тот же результат — иначе «плавающая» настройка неотлаживаема);</li>
 *   <li>конфигурация устройства — база, самый низкий приоритет (её поля никем не перекрыты,
 *       если ни один профиль их не задаёт).</li>
 * </ol>
 *
 * <p><b>Слияние — по полям, а не «профиль целиком».</b> Побеждает профиль с наивысшим
 * приоритетом, который <b>это поле</b> задаёт. Поэтому «профиль компании задаёт Wi-Fi, профиль
 * киоска задаёт GPS» не конфликтуют, а не заданные поля остаются из конфигурации.
 *
 * <p>Класс чистый (без Spring, БД и логирования) — проверяется {@code EffectiveSettingsResolverTest}.
 */
public final class EffectiveSettingsResolver {

    /** Конфигурация профиля «идёт после всех»: если приоритет не задавали, порядок предсказуем. */
    public static final int DEFAULT_PRIORITY = 100;

    /** Применимый к устройству профиль вместе с его позицией в порядке применения. */
    public record Applicable(
            String profileId,
            String profileName,
            Scope scope,
            String targetId,
            int priority,
            int groupDepth,
            Map<String, String> settings) {
    }

    /** Итоговое значение поля и то, кто его задал. */
    public record Applied(String key, String value, String profileId, String profileName, Scope scope) {
    }

    /**
     * Результат наложения: применённые значения по полям + ключи, которые применить не удалось
     * (неизвестное поле или некорректное значение — возможно только при ручной правке БД;
     * вызывающий код пишет об этом {@code WARN}, чтобы «тихая» потеря настройки была видна)
     * + ключи, заблокированные защитой (опасное поле из профиля уровня {@code GROUP}).
     */
    public record Result(Map<String, Applied> applied, List<String> skippedFields,
                         List<String> blockedFields) {

        /** Совместимый конструктор: без заблокированных полей. */
        public Result(Map<String, Applied> applied, List<String> skippedFields) {
            this(applied, skippedFields, List.of());
        }

        public boolean hasOverrides() {
            return !applied.isEmpty();
        }
    }

    /**
     * Порядок применения профилей: сильнейший — первым.
     * Один компаратор используется и здесь, и в панельном списке (порядок в UI = порядок применения).
     */
    public static final Comparator<Applicable> ORDER = (a, b) -> {
        int byScope = Integer.compare(scopeRank(a.scope()), scopeRank(b.scope()));
        if (byScope != 0) return byScope;
        int byDepth = Integer.compare(b.groupDepth(), a.groupDepth());
        if (byDepth != 0) return byDepth;
        int byPriority = Integer.compare(a.priority(), b.priority());
        if (byPriority != 0) return byPriority;
        return compareNullSafe(a.profileId(), b.profileId());
    };

    private EffectiveSettingsResolver() {
    }

    /** Профили в порядке применения (сильнейшие первыми). Входной список не изменяется. */
    public static List<Applicable> ordered(List<Applicable> profiles) {
        List<Applicable> copy = new ArrayList<>(profiles == null ? List.of() : profiles);
        copy.sort(ORDER);
        return copy;
    }

    /**
     * Накладывает профили на уже собранную конфигурацию устройства (мутирует {@code target}) и
     * возвращает карту источников.
     *
     * <p>Вызывать в конце сборки конфигурации: тогда профиль перекрывает и значения из
     * конфигурации, и значения из глобальных настроек панели (например, политику геолокации).
     */
    public static Result apply(ServerConfig target, List<Applicable> profiles) {
        Map<String, Applied> applied = new LinkedHashMap<>();
        List<String> skipped = new ArrayList<>();
        List<String> blocked = new ArrayList<>();
        if (profiles == null || profiles.isEmpty()) {
            return new Result(applied, skipped, blocked);
        }

        for (Applicable profile : ordered(profiles)) {
            for (Map.Entry<String, String> entry : profile.settings().entrySet()) {
                String key = entry.getKey();
                if (key == null || applied.containsKey(key)) continue;   // сильнейший уже задал
                String value = entry.getValue();
                if (value == null || value.isBlank()) continue;          // «поле не задано»

                // Опасные поля (смена сервера, VPN-lockdown, restrictions, TOTP, стирание данных)
                // допустимы ТОЛЬКО в профиле уровня устройства (ADR-022 §2.5). Профиль на группе
                // изменил бы весь парк, поэтому поле пропускается — даже если попало в БД в обход API.
                if (profile.scope() != Scope.DEVICE && ProfileFieldCatalog.isDangerous(key)) {
                    blocked.add(key);
                    continue;
                }

                String problem = ProfileFieldCatalog.validate(key, value);
                if (problem != null) {
                    skipped.add(key);
                    continue;
                }
                String normalized = ProfileFieldCatalog.normalize(key, value);
                // target == null — значения нужны только как «источники» (серверные политики и
                // предпросмотр): записывать нечего, конфигурация устройства не мутируется.
                if (target != null) {
                    ProfileFieldCatalog.apply(target, key, normalized);
                }
                applied.put(key, new Applied(key, normalized, profile.profileId(),
                        profile.profileName(), profile.scope()));
            }
        }
        return new Result(applied, skipped, blocked);
    }

    private static int scopeRank(Scope scope) {
        return scope == Scope.DEVICE ? 0 : 1;
    }

    private static int compareNullSafe(String left, String right) {
        if (left == null && right == null) return 0;
        if (left == null) return 1;
        if (right == null) return -1;
        return left.compareTo(right);
    }
}
