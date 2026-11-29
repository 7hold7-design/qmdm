package com.qmdm.service.group;

import com.qmdm.model.Group;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Дерево групп (компании и проекты): чистые операции над узлами.
 *
 * <p><b>Зачем отдельный класс.</b> Иерархия — источник ошибок, которых не видно в UI: цикл
 * (узел становится своим предком), перенос узла внутрь собственного потомка, слишком глубокая
 * ветка, неоднозначное имя при разборе пути из enrollment. Здесь это выражено функциями
 * <b>без Spring и без БД</b> — их покрывает {@code GroupTreePolicyTest}, а сервис лишь применяет
 * результат (проверка «до записи», а не «после падения»).
 *
 * <p>Идентификаторы — строки {@code Group#getId()}; {@code parentId == null} означает корень.
 * Обходы устойчивы к данным с циклом (такое встречается в испорченных выгрузках): вместо
 * бесконечности возвращается ограниченный результат.
 */
public final class GroupTreePolicy {

    /** Предельная глубина дерева: защита от «полки» вместо структуры и от случайных цепочек. */
    public static final int MAX_DEPTH = 10;

    private GroupTreePolicy() {
    }

    /** Индекс «id → узел». */
    public static Map<String, Group> byId(Collection<Group> groups) {
        Map<String, Group> result = new HashMap<>();
        if (groups == null) return result;
        for (Group g : groups) {
            if (g != null && g.getId() != null) result.put(g.getId(), g);
        }
        return result;
    }

    /** Индекс «родитель → дети». Ключ {@code null} — корневые узлы. Порядок — как пришёл из БД. */
    public static Map<String, List<Group>> childrenIndex(Collection<Group> groups) {
        Map<String, List<Group>> result = new LinkedHashMap<>();
        if (groups == null) return result;
        for (Group g : groups) {
            if (g == null) continue;
            result.computeIfAbsent(g.getParentId(), key -> new ArrayList<>()).add(g);
        }
        return result;
    }

    /**
     * Путь id от корня до узла включительно (последний элемент — сам узел).
     *
     * <p>Если в данных цикл, обход останавливается на повторно встреченном узле: лучше показать
     * частичный путь, чем повесить запрос.
     */
    public static List<String> pathIds(String id, Map<String, Group> byId) {
        List<String> reversed = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        String current = id;
        while (current != null && seen.add(current)) {
            reversed.add(current);
            Group group = byId.get(current);
            current = group == null ? null : group.getParentId();
        }
        List<String> path = new ArrayList<>(reversed.size());
        for (int i = reversed.size() - 1; i >= 0; i -= 1) path.add(reversed.get(i));
        return path;
    }

    /** Путь из имён (хлебные крошки, сообщения). Неизвестные узлы пропускаются. */
    public static List<String> pathNames(String id, Map<String, Group> byId) {
        List<String> names = new ArrayList<>();
        for (String nodeId : pathIds(id, byId)) {
            Group group = byId.get(nodeId);
            if (group != null && group.getName() != null) names.add(group.getName());
        }
        return names;
    }

    /** Глубина узла: корень = 1. При некорректной цепочке возвращает длину найденного пути. */
    public static int depth(String id, Map<String, Group> byId) {
        return pathIds(id, byId).size();
    }

    /** Высота поддерева: лист = 1. */
    public static int height(String id, Map<String, List<Group>> index) {
        if (id == null) return 0;
        List<Group> children = index.get(id);
        if (children == null || children.isEmpty()) return 1;
        int max = 1;
        for (Group child : children) {
            max = Math.max(max, 1 + height(child.getId(), index));
        }
        return max;
    }

    /** Узел и все его потомки (включая сам узел), в порядке обхода сверху вниз. */
    public static List<String> subtreeIds(String id, Map<String, List<Group>> index) {
        List<String> result = new ArrayList<>();
        if (id == null) return result;
        collectSubtree(id, index, new LinkedHashSet<>(), result);
        return result;
    }

    private static void collectSubtree(String id, Map<String, List<Group>> index,
                                       Set<String> visited, List<String> out) {
        if (id == null || !visited.add(id)) return;
        out.add(id);
        List<Group> children = index.get(id);
        if (children == null) return;
        for (Group child : children) {
            collectSubtree(child.getId(), index, visited, out);
        }
    }

    /**
     * Проверка переноса узла к новому родителю.
     *
     * @return {@code null}, если перенос допустим, иначе — причина отказа словами
     *         (панель покажет её как {@code 400}: администратор должен понять, что именно не так)
     */
    public static String reparentProblem(String id, String newParentId,
                                         Map<String, Group> byId, Map<String, List<Group>> index) {
        if (id == null || !byId.containsKey(id)) return "Узел не найден";
        if (Objects.equals(id, newParentId)) return "Узел нельзя сделать родителем самому себе";
        if (newParentId == null) return null; // перенос в корень — допустимо
        if (!byId.containsKey(newParentId)) return "Родитель не найден";
        if (subtreeIds(id, index).contains(newParentId)) {
            return "Нельзя перенести узел внутрь собственного потомка";
        }
        int newDepth = depth(newParentId, byId) + height(id, index);
        if (newDepth > MAX_DEPTH) {
            return "Превышена предельная глубина дерева (" + MAX_DEPTH + " уровней)";
        }
        return null;
    }

    /** Результат разбора пути: найденный узел либо причина отказа (для {@code WARN} в логе). */
    public record ResolveResult(Group group, String problem) {

        public boolean found() {
            return group != null;
        }

        public static ResolveResult ok(Group group) {
            return new ResolveResult(group, null);
        }

        public static ResolveResult fail(String problem) {
            return new ResolveResult(null, problem);
        }
    }

    /**
     * Разбор группы из enrollment: {@code "My Company/Sales Devices"} либо одиночное имя.
     *
     * <p>Имя без пути допускается <b>только если оно однозначно</b> во всём дереве: иначе
     * устройство попало бы «в первую попавшуюся» компанию — это тихая ошибка. При неоднозначности
     * возвращаем причину: вызывающий код пишет {@code WARN} и оставляет устройство без группы
     * (enrollment при этом не ломается).
     *
     * <p>Сравнение имён — без учёта регистра и лишних пробелов; разделители пути — {@code /} и {@code \}.
     */
    public static ResolveResult resolveByPath(String rawPath, Collection<Group> groups) {
        List<String> segments = splitPath(rawPath);
        if (segments.isEmpty()) return ResolveResult.fail("Путь группы пуст");
        if (groups == null || groups.isEmpty()) return ResolveResult.fail("В системе нет групп");

        if (segments.size() == 1) {
            List<Group> matches = new ArrayList<>();
            for (Group g : groups) {
                if (nameEquals(g.getName(), segments.get(0))) matches.add(g);
            }
            if (matches.isEmpty()) return ResolveResult.fail("Группа '" + segments.get(0) + "' не найдена");
            if (matches.size() > 1) {
                return ResolveResult.fail("Имя '" + segments.get(0) + "' встречается " + matches.size()
                        + " раз — укажите полный путь (Company/Group)");
            }
            return ResolveResult.ok(matches.get(0));
        }

        Map<String, List<Group>> index = childrenIndex(groups);
        List<Group> candidates = new ArrayList<>();
        for (Group root : index.getOrDefault(null, List.of())) {
            if (nameEquals(root.getName(), segments.get(0))) candidates.add(root);
        }
        if (candidates.isEmpty()) return ResolveResult.fail("Группа '" + segments.get(0) + "' не найдена");
        if (candidates.size() > 1) {
            return ResolveResult.fail("Компания '" + segments.get(0) + "' встречается "
                    + candidates.size() + " раз — неоднозначный путь");
        }

        Group current = candidates.get(0);
        for (int i = 1; i < segments.size(); i += 1) {
            Group next = null;
            int matches = 0;
            for (Group child : index.getOrDefault(current.getId(), List.of())) {
                if (nameEquals(child.getName(), segments.get(i))) {
                    next = child;
                    matches += 1;
                }
            }
            if (next == null) {
                return ResolveResult.fail("В группе '" + current.getName() + "' нет подгруппы '"
                        + segments.get(i) + "'");
            }
            if (matches > 1) {
                return ResolveResult.fail("В группе '" + current.getName() + "' имя '"
                        + segments.get(i) + "' встречается " + matches + " раз");
            }
            current = next;
        }
        return ResolveResult.ok(current);
    }

    /** Разбор строки пути: разделители {@code /} и {@code \}, пустые сегменты отбрасываются. */
    public static List<String> splitPath(String rawPath) {
        List<String> segments = new ArrayList<>();
        if (rawPath == null) return segments;
        for (String part : rawPath.replace('\\', '/').split("/")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) segments.add(trimmed);
        }
        return segments;
    }

    private static boolean nameEquals(String left, String right) {
        return left != null && right != null
                && left.trim().toLowerCase(Locale.ROOT).equals(right.trim().toLowerCase(Locale.ROOT));
    }
}
