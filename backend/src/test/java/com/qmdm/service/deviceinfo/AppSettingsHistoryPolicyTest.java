package com.qmdm.service.deviceinfo;

import com.qmdm.dto.hmdm.ApplicationSetting;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты политики истории «Настроек приложений» ({@link AppSettingsHistoryPolicy}, техдолг №45.3).
 * Политика — чистые функции, поэтому тесты без Spring и БД.
 */
class AppSettingsHistoryPolicyTest {

    private static ApplicationSetting setting(String pkg, String name, String value, long ts) {
        ApplicationSetting s = new ApplicationSetting();
        s.setPackageId(pkg);
        s.setName(name);
        s.setValue(value);
        s.setLastUpdate(ts);
        return s;
    }

    @Test
    @DisplayName("Новая настройка → FIRST_SEEN (со значением и reportedAt устройства)")
    void firstSeen() {
        List<AppSettingsHistoryPolicy.Change> changes =
                AppSettingsHistoryPolicy.diff(List.of(), List.of(setting("a.b", "x", "1", 10)));

        assertEquals(1, changes.size());
        assertEquals(AppSettingsHistoryPolicy.ChangeType.FIRST_SEEN, changes.get(0).changeType());
        assertEquals("1", changes.get(0).value());
        assertEquals(10L, changes.get(0).reportedAt());
    }

    @Test
    @DisplayName("Изменение значения → CHANGED (берётся новое значение)")
    void changed() {
        List<AppSettingsHistoryPolicy.Change> changes = AppSettingsHistoryPolicy.diff(
                List.of(setting("a.b", "x", "1", 10)),
                List.of(setting("a.b", "x", "2", 20)));

        assertEquals(1, changes.size());
        assertEquals(AppSettingsHistoryPolicy.ChangeType.CHANGED, changes.get(0).changeType());
        assertEquals("2", changes.get(0).value());
        assertEquals(20L, changes.get(0).reportedAt());
    }

    @Test
    @DisplayName("То же значение → изменений нет (журнал не «шумит» одинаковыми строками)")
    void noChange() {
        assertTrue(AppSettingsHistoryPolicy.diff(
                List.of(setting("a.b", "x", "1", 10)),
                List.of(setting("a.b", "x", "1", 999))).isEmpty());
    }

    @Test
    @DisplayName("Настройка исчезла из снимка → REMOVED, value = null")
    void removed() {
        List<AppSettingsHistoryPolicy.Change> changes = AppSettingsHistoryPolicy.diff(
                List.of(setting("a.b", "x", "1", 10)), List.of());

        assertEquals(1, changes.size());
        assertEquals(AppSettingsHistoryPolicy.ChangeType.REMOVED, changes.get(0).changeType());
        assertNull(changes.get(0).value());
    }

    @Test
    @DisplayName("null-аргументы безопасны (пустой предыдущий снимок → всё FIRST_SEEN)")
    void nullSafe() {
        assertTrue(AppSettingsHistoryPolicy.diff(null, null).isEmpty());
        assertEquals(1, AppSettingsHistoryPolicy.diff(null, List.of(setting("a.b", "x", "1", 1))).size());
        assertEquals(1, AppSettingsHistoryPolicy.diff(List.of(setting("a.b", "x", "1", 1)), null).size());
    }

    @Test
    @DisplayName("Порядок детерминирован: по packageId, затем name")
    void deterministicOrder() {
        List<AppSettingsHistoryPolicy.Change> changes = AppSettingsHistoryPolicy.diff(List.of(), List.of(
                setting("z.z", "b", "1", 1),
                setting("a.a", "c", "1", 1),
                setting("a.a", "a", "1", 1)));

        assertEquals(List.of("a.a", "a.a", "z.z"),
                changes.stream().map(AppSettingsHistoryPolicy.Change::packageId).toList());
        assertEquals(List.of("a", "c", "b"),
                changes.stream().map(AppSettingsHistoryPolicy.Change::name).toList());
    }

    @Test
    @DisplayName("previousValue заполняется (CHANGED/REMOVED — прежнее значение; FIRST_SEEN — null)")
    void previousValuePopulated() {
        var firstSeen = AppSettingsHistoryPolicy.diff(List.of(), List.of(setting("a.b", "x", "1", 1)));
        assertNull(firstSeen.get(0).previousValue());

        var changed = AppSettingsHistoryPolicy.diff(
                List.of(setting("a.b", "x", "1", 1)), List.of(setting("a.b", "x", "2", 2)));
        assertEquals("1", changed.get(0).previousValue());
        assertEquals("2", changed.get(0).value());

        var removed = AppSettingsHistoryPolicy.diff(List.of(setting("a.b", "x", "1", 1)), List.of());
        assertEquals("1", removed.get(0).previousValue());
        assertNull(removed.get(0).value());
    }

    @Test
    @DisplayName("alertable: только CHANGED и REMOVED (FIRST_SEEN отсекается)")
    void alertableFiltersFirstSeen() {
        var changes = AppSettingsHistoryPolicy.diff(
                List.of(setting("a.b", "changed", "1", 1), setting("a.b", "removed", "1", 1)),
                List.of(setting("a.b", "changed", "2", 2), setting("a.b", "firstseen", "9", 9)));

        var alertable = AppSettingsHistoryPolicy.alertable(changes);
        assertEquals(2, alertable.size());
        assertTrue(alertable.stream()
                .noneMatch(c -> c.changeType() == AppSettingsHistoryPolicy.ChangeType.FIRST_SEEN));
    }

    @Test
    @DisplayName("alertable: null и пустой список безопасны")
    void alertableNullSafe() {
        assertTrue(AppSettingsHistoryPolicy.alertable(null).isEmpty());
        assertTrue(AppSettingsHistoryPolicy.alertable(List.of()).isEmpty());
    }
}
