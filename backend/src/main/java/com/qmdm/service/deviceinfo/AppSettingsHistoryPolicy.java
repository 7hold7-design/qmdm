package com.qmdm.service.deviceinfo;

import com.qmdm.dto.hmdm.ApplicationSetting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Политика истории «Настроек приложений» (техдолг №45.3) — <b>чистые функции</b> без Spring и БД.
 *
 * <p><b>Зачем.</b> Устройство присылает снимок фактических значений в R3; сервер уже умеет
 * сохранять <i>текущее</i> значение (срез 1) и применять его в конфигурацию (срез 2). Не хватает
 * <b>истории</b>: что менялось и когда. Детект изменения делается <b>здесь</b> — сравнением
 * «предыдущий снимок → текущий», чтобы в журнал попадали только реальные переходы (журнал не «шумит»
 * одинаковыми строками).
 *
 * <p>Типы переходов: {@link ChangeType#FIRST_SEEN} (появилась), {@link ChangeType#CHANGED}
 * (значение изменилось), {@link ChangeType#REMOVED} (исчезла). Ключ настройки — {@code <packageId>.<имя>}.
 */
public final class AppSettingsHistoryPolicy {

    private AppSettingsHistoryPolicy() {
    }

    /** Тип перехода значения. */
    public enum ChangeType {
        FIRST_SEEN,
        CHANGED,
        REMOVED
    }

    /**
     * Одно изменение настройки (неизменяемый носитель).
     *
     * @param value         новое значение ({@code null} для {@code REMOVED})
     * @param previousValue прежнее значение ({@code null} для {@code FIRST_SEEN}); в журнал не пишется,
     *                      нужно для текста оповещений
     */
    public record Change(String packageId, String name, String value, String previousValue,
                         ChangeType changeType, long reportedAt) {
    }

    /**
     * Вычисляет переходы между предыдущим и текущим снимками.
     *
     * <p>Снимки предполагаются уже нормализованными ({@link DeviceReportedSettingsPolicy#sanitize}):
     * строки без {@code null}/битых форматов. Дубликатов нет (дедупликация выполнена политикой снимка).
     * Порядок результата детерминирован (по {@code packageId}, затем {@code name}, затем типу) —
     * для стабильных тестов.
     *
     * @return список изменений; пустой, если ничего не изменилось (в т.ч. при {@code null}-аргументах)
     */
    public static List<Change> diff(List<ApplicationSetting> previous, List<ApplicationSetting> current) {
        Map<String, ApplicationSetting> previousByKey = index(previous);
        Map<String, ApplicationSetting> currentByKey = index(current);

        List<Change> changes = new ArrayList<>();

        for (Map.Entry<String, ApplicationSetting> entry : currentByKey.entrySet()) {
            ApplicationSetting cur = entry.getValue();
            ApplicationSetting prev = previousByKey.get(entry.getKey());
            if (prev == null) {
                changes.add(new Change(cur.getPackageId(), cur.getName(), cur.getValue(), null,
                        ChangeType.FIRST_SEEN, cur.getLastUpdate()));
            } else if (!Objects.equals(prev.getValue(), cur.getValue())) {
                changes.add(new Change(cur.getPackageId(), cur.getName(), cur.getValue(), prev.getValue(),
                        ChangeType.CHANGED, cur.getLastUpdate()));
            }
        }

        for (Map.Entry<String, ApplicationSetting> entry : previousByKey.entrySet()) {
            if (!currentByKey.containsKey(entry.getKey())) {
                ApplicationSetting prev = entry.getValue();
                changes.add(new Change(prev.getPackageId(), prev.getName(), null, prev.getValue(),
                        ChangeType.REMOVED, prev.getLastUpdate()));
            }
        }

        changes.sort(Comparator.comparing(Change::packageId)
                .thenComparing(Change::name)
                .thenComparing(change -> change.changeType().name()));
        return changes;
    }

    /**
     * Отбирает переходы, достойные оповещения: {@code CHANGED} и {@code REMOVED}.
     *
     * <p>{@code FIRST_SEEN} исключён намеренно: появление настройки при первом отчёте — это «базовая
     * линия» устройства, а не изменение; оповещение о нём дало бы шум на enrollment (§3.2 среза 4).
     */
    public static List<Change> alertable(List<Change> changes) {
        List<Change> result = new ArrayList<>();
        if (changes == null) {
            return result;
        }
        for (Change change : changes) {
            if (change.changeType() == ChangeType.CHANGED || change.changeType() == ChangeType.REMOVED) {
                result.add(change);
            }
        }
        return result;
    }

    /** Индексирует снимок по ключу {@code <packageId>.<имя>}; {@code null}/неполные записи пропускаются. */
    private static Map<String, ApplicationSetting> index(List<ApplicationSetting> snapshot) {
        Map<String, ApplicationSetting> byKey = new LinkedHashMap<>();
        if (snapshot == null) {
            return byKey;
        }
        for (ApplicationSetting item : snapshot) {
            if (item == null || item.getPackageId() == null || item.getName() == null) {
                continue;
            }
            byKey.put(item.getPackageId() + "." + item.getName(), item);
        }
        return byKey;
    }
}
