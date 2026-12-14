package com.qmdm.service.profile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Слияние <b>коллекций</b> профиля с базовыми списками конфигурации (Phase 3).
 *
 * <p><b>Правила.</b> База — списки конфигурации (приложения, файлы, APN, действия, настройки
 * приложений). Профили применяются <b>от сильнейшего к слабейшему</b>
 * ({@link EffectiveSettingsResolver#ORDER}) и каждый вид обрабатывается стратегией профиля:
 * <ul>
 *   <li>{@code ADD} — элементы профиля добавляются к текущему результату (одноимённый по ключу
 *       переопределяется профилем);</li>
 *   <li>{@code EXCLUDE} — элементы с указанными ключами удаляются;</li>
 *   <li>{@code REPLACE} — текущий результат по виду отбрасывается, остаются элементы профиля.</li>
 * </ul>
 *
 * <p>Стратегию задаёт профиль, поэтому композиция предсказуема: «профиль компании добавил
 * приложение, профиль киоска исключил его» даёт исключение, а не спор двух наборов.
 *
 * <p>Класс чистый (без Spring, БД и Jackson) — проверяется {@code CollectionMergePolicyTest}.
 */
public final class CollectionMergePolicy {

    /** Один элемент профиля: ключ идентичности + payload ({@code null} для {@code EXCLUDE}). */
    public record Item(String kind, String strategy, String itemKey, Map<String, Object> payload) {
    }

    /** Итог слияния по одному виду: элементы в порядке применения + кто их задал. */
    public record Applied(String kind, String strategy, int count, String profileId, String profileName) {
    }

    /**
     * Применяет коллекции профилей к базовым спискам.
     *
     * @param base     {@code kind → (itemKey → payload)} — списки из конфигурации (не изменяются)
     * @param profiles применимые профили в порядке применения (сильнейший первым); пустые
     *                 коллекции профиля игнорируются
     * @return {@code kind → (itemKey → payload)} — итоговые списки
     */
    public static Map<String, LinkedHashMap<String, Map<String, Object>>> merge(
            Map<String, ? extends Map<String, Map<String, Object>>> base,
            List<ProfileCollections> profiles) {

        Map<String, LinkedHashMap<String, Map<String, Object>>> result = new LinkedHashMap<>();
        if (base != null) {
            base.forEach((kind, items) -> result.put(kind, new LinkedHashMap<>(items)));
        }
        if (profiles == null) {
            return result;
        }

        // Судьбу элемента решает СИЛЬНЕЙШИЙ профиль, который о нём высказался: иначе слабейший
        // ADD «возвращал» бы элемент, который сильнейший профиль исключил (или заменил).
        Map<String, Set<String>> decided = new LinkedHashMap<>();
        Set<String> replaced = new LinkedHashSet<>();

        for (ProfileCollections profile : profiles) {
            if (profile == null || profile.itemsByKind() == null) {
                continue;
            }
            for (Map.Entry<String, List<Item>> entry : profile.itemsByKind().entrySet()) {
                String kind = entry.getKey();
                List<Item> items = entry.getValue();
                if (kind == null || items == null || items.isEmpty()) {
                    continue;
                }
                ProfileCollectionRegistry.Strategy strategy =
                        ProfileCollectionRegistry.findStrategy(items.get(0).strategy())
                                .orElse(ProfileCollectionRegistry.Strategy.ADD);
                LinkedHashMap<String, Map<String, Object>> current =
                        result.computeIfAbsent(kind, key -> new LinkedHashMap<>());
                Set<String> decidedKeys = decided.computeIfAbsent(kind, key -> new LinkedHashSet<>());

                if (strategy == ProfileCollectionRegistry.Strategy.REPLACE
                        && replaced.add(kind)) {
                    // База отбрасывается один раз — сильнейшим профилем со стратегией REPLACE.
                    current.clear();
                }

                for (Item item : items) {
                    String key = item.itemKey();
                    if (key == null || !decidedKeys.add(key)) {
                        continue;   // ключ уже решён более сильным профилем
                    }
                    switch (strategy) {
                        case EXCLUDE -> current.remove(key);
                        case ADD, REPLACE -> {
                            if (item.payload() != null) {
                                current.put(key, item.payload());
                            }
                        }
                    }
                }
            }
        }
        return result;
    }

    /** Какие профили и с какими стратегиями повлияли на результат (для «симулятора» и подсказок). */
    public static List<Applied> describe(List<ProfileCollections> profiles) {
        List<Applied> applied = new ArrayList<>();
        if (profiles == null) {
            return applied;
        }
        for (ProfileCollections profile : profiles) {
            if (profile == null || profile.itemsByKind() == null) {
                continue;
            }
            profile.itemsByKind().forEach((kind, items) -> {
                if (kind == null || items == null || items.isEmpty()) {
                    return;
                }
                applied.add(new Applied(kind, items.get(0).strategy(), items.size(),
                        profile.profileId(), profile.profileName()));
            });
        }
        return applied;
    }

    /** Коллекции одного профиля: {@code kind → элементы} (в порядке position). */
    public record ProfileCollections(String profileId, String profileName,
                                     Map<String, List<Item>> itemsByKind) {
    }
}
